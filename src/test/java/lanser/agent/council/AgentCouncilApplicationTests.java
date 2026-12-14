package lanser.agent.council;

import lanser.agent.council.agent.AgentType;
import lanser.agent.council.entity.User;
import lanser.agent.council.orchestration.RoundStore;
import lanser.agent.council.realtime.CouncilSocket;
import lanser.agent.council.repo.DiscussionRepository;
import lanser.agent.council.repo.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest(properties = {
        "spring.datasource.url=${COUNCIL_TEST_URL:jdbc:h2:mem:council;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1}",
        "spring.datasource.username=${COUNCIL_TEST_USER:sa}",
        "spring.datasource.password=${COUNCIL_TEST_PASSWORD:}",
        "council.admin.username=admin", "council.admin.password=local-test-password",
        "council.agent-config.enabled=true", "council.agent-config.auto-detect=true",
        "council.agent-config.path=src/test/resources/agent-config",
        "council.projects-root=.", "security.jwt.secret="
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Import(FakeAgents.class)
class AgentCouncilApplicationTests {
    private static final String PROJECTS = "/api/v1/projects";
    private static final String DISCUSSIONS = "/api/v1/discussions";
    @Autowired FakeAgents agents;
    @Autowired RoundStore rounds;
    @Autowired DiscussionRepository discussions;
    @Autowired MockMvc mvc;
    @Autowired CouncilSocket socket;
    @Autowired JwtDecoder decoder;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder encoder;
    private String token;
    private long project;

    private JsonNode call(MockHttpServletRequestBuilder request, int expected, Object body) throws Exception {
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.contentType("application/json").content(json.writeValueAsBytes(body));
        var result = mvc.perform(request).andReturn().getResponse();
        assertEquals(expected, result.getStatus(), () -> request.toString() + " " + result.getStatus());
        return json.readTree(result.getContentAsByteArray());
    }

    private String login(String username) throws Exception {
        token = null;
        return call(post("/api/auth/login"), 200, Map.of("username", username,
                "password", "local-test-password")).get("accessToken").asString();
    }

    @BeforeEach
    void setup() throws Exception {
        agents.reset();
        token = login("admin");
        project = call(post(PROJECTS), 201, Map.of("name", "Council", "projectPath", ".")).get("id").asLong();
    }

    private String createDiscussion() throws Exception {
        var d = call(post(DISCUSSIONS), 201, Map.of("projectId", project, "title", "Architecture",
                "firstMessage", "Как хранить решения?"));
        assertEquals("OPEN", d.get("status").asString());
        return DISCUSSIONS + "/" + d.get("id").asLong();
    }

    @Test
    void detectsStackAndQuestionAndKeepsSkillsAcrossResume() throws Exception {
        String endpoint = PROJECTS + "/" + project + "/agent-config";
        var preview = call(get(endpoint), 200, null);
        assertEquals("jvm-spring-engineering", preview.at("/stack/JVM").asString());
        assertEquals("typescript-engineering", preview.at("/stack/TypeScript").asString());
        assertTrue(preview.at("/settings/enabled").asBoolean());
        var path = createDiscussion();
        call(post(path + "/messages"), 201, Map.of("text", "Ревью PostgreSQL"));
        agents.failing = Set.of(AgentType.CLAUDE);
        call(post(path + "/start"), 202, null);
        await(path, "WAITING_FOR_DECISION");
        agents.failing = Set.of();
        call(post(path + "/resume"), 202, null);
        var result = await(path, "WAITING_FOR_DECISION");
        assertEquals(7, agents.prompts.size());
        for (var prompt : agents.prompts) {
            for (var marker : List.of("fixture global", "fixture review", "fixture database", "fixture jvm", "fixture ts")) {
                assertTrue(prompt.contains(marker), marker);
            }
            assertTrue(prompt.contains("Agent Council is a local web application"));
        }
        for (var run : result.get("runs")) assertEquals(4, run.get("skills").size());
        assertFalse(result.toString().contains("fixture"));
    }

    @Test
    void persistsManualSelectionPerProjectAndRejectsUnknownNames() throws Exception {
        var path = createDiscussion();
        String endpoint = PROJECTS + "/" + project + "/agent-config";
        var settings = json.createObjectNode().put("enabled", true).put("projectRules", false)
                .put("globalRules", false).put("autoSkills", false).put("detectStack", true);
        for (String name : List.of("../etc", "unknown-skill")) {
            settings.putArray("manualSkills").add(name);
            call(put(endpoint), 400, settings);
        }
        settings.putArray("manualSkills").add("engineering-review");
        call(put(endpoint), 200, settings);
        var saved = call(get(endpoint), 200, null).get("settings");
        assertEquals(settings, saved);
        var other = call(post(PROJECTS), 201, Map.of("name", "Other", "projectPath", ".")).get("id").asLong();
        assertTrue(call(get(PROJECTS + "/" + other + "/agent-config"), 200, null).at("/settings/autoSkills").asBoolean());
        call(post(path + "/start"), 202, null);
        for (var run : await(path, "WAITING_FOR_DECISION").get("runs")) {
            assertEquals(1, run.get("skills").size());
            assertEquals("engineering-review", run.at("/skills/0").asString());
        }
        for (var prompt : agents.prompts) {
            assertTrue(prompt.contains("fixture review"));
            assertFalse(prompt.contains("fixture global"));
            assertFalse(prompt.contains("fixture jvm"));
            assertFalse(prompt.contains("Agent Council is a local web application"));
        }
        users.save(new User("other-config-owner", encoder.encode("local-test-password")));
        token = login("other-config-owner");
        call(get(endpoint), 404, null);
        call(put(endpoint), 404, settings);
    }

    private String meet() throws Exception {
        var result = call(post(DISCUSSIONS), 201, Map.of("projectId", project, "title", "Design", "meet", true));
        assertTrue(result.get("meet").asBoolean());
        assertEquals(2, result.get("maxRounds").asInt());
        return DISCUSSIONS + "/" + result.get("id").asLong();
    }

    @Test
    void meetTalksInOrderAndWaitsForHumanFollowUp() throws Exception {
        var path = meet();
        assertEquals(0, agents.calls.get());
        var turn = Map.of("cycle", 0, "text", "Какую БД выбрать?");
        call(post(createDiscussion() + "/meet/turn"), 409, turn);
        call(post(path + "/meet/turn"), 202, turn);
        var view = await(path, "WAITING_FOR_DECISION");
        assertFalse(view.get("consensus").asBoolean());
        assertEquals(2, agents.calls.get());
        var history = call(get(path + "/messages"), 200, null);
        assertEquals(1, history.at("/content/0/cycle").asInt());
        assertEquals("CODEX", history.at("/content/1/agent").asString());
        assertEquals("CLAUDE", history.at("/content/2/agent").asString());
        call(post(path + "/resume"), 409, null);
        call(post(path + "/meet/turn"), 409, turn);
        call(post(path + "/meet/turn"), 202, Map.of("cycle", 1, "text", "Что с индексами?"));
        view = await(path, "WAITING_FOR_DECISION");
        assertEquals(2, view.get("cycle").asInt());
        assertTrue(agents.prompts.peek().contains("Какую БД выбрать?"));
        assertEquals(4, agents.calls.get());
        call(post(path + "/decisions"), 201, Map.of("version",view.get("version").asLong(),
                "summary","Postgres","outcome","APPROVE"));
        await(path, "RESOLVED");
        call(post(path + "/meet/turn"), 409, Map.of("cycle",2,"text","Late"));
    }

    @Test
    void pauseAndResumeMeetOnlyRetriesInterruptedSpeaker() throws Exception {
        var path = meet();
        agents.entered = new CountDownLatch(1);
        agents.release = new CountDownLatch(1);
        agents.slowClaude = true;
        call(post(path + "/meet/turn"), 202, Map.of("cycle", 0, "text", "Проверка"));
        assertTrue(agents.entered.await(2, TimeUnit.SECONDS));
        call(post(path + "/pause"), 200, null);
        agents.release = null;
        call(post(path + "/resume"), 202, null);
        await(path, "WAITING_FOR_DECISION");
        assertEquals(3, agents.calls.get());
        assertEquals(3, call(get(path + "/messages"), 200, null).get("totalElements").asInt());
    }

    @Test
    void interruptMeetReplacesActiveTurnAndEndStopsNewWork() throws Exception {
        var path = meet();
        agents.entered = new CountDownLatch(1);
        agents.release = new CountDownLatch(1);
        call(post(path + "/meet/turn"), 202, Map.of("cycle",0,"text","First"));
        assertTrue(agents.entered.await(2, TimeUnit.SECONDS));
        agents.release = null;
        call(post(path + "/meet/turn"), 202, Map.of("cycle",1,"text","Second"));
        await(path, "WAITING_FOR_DECISION");
        var history = call(get(path + "/messages"), 200, null);
        assertEquals(4, history.get("totalElements").asInt());
        assertFalse(history.toString().contains("late result"));
        assertEquals("ENDED", call(post(path + "/cancel"), 200, null).get("status").asString());
        call(post(path + "/meet/turn"), 409, Map.of("cycle",2,"text","Third"));
    }

    @Test
    void authenticatesAndPagesHistory() throws Exception {
        var path = createDiscussion();
        assertEquals("admin", call(get("/api/auth/me"), 200, null).get("username").asString());
        call(post(path + "/messages"), 201, Map.of("text", "Уточнение"));
        var first = call(get(path + "/messages?size=1"), 200, null);
        assertEquals(2, first.get("totalElements").asInt());
        assertEquals("Как хранить решения?", first.at("/content/0/text").asString());
        assertEquals("Уточнение", call(get(path + "/messages?size=1&page=1"), 200, null)
                .at("/content/0/text").asString());
        call(put(path + "/participants"), 200, Map.of("agents", java.util.List.of("CLAUDE")));
        assertEquals("CLAUDE", call(get(path), 200, null).at("/agents/0").asString());
        assertEquals(1, call(get(DISCUSSIONS + "?projectId=" + project), 200, null).get("totalElements").asInt());
    }

    @Test
    void isolatesOwners() throws Exception {
        var path = createDiscussion();
        users.save(new User("another", encoder.encode("local-test-password")));
        token = login("another");
        assertEquals(0, call(get(PROJECTS), 200, null).get("totalElements").asInt());
        call(get(path), 404, null);
        call(post(DISCUSSIONS), 404, Map.of("projectId", project, "title", "Hidden"));
        call(get(path + "/messages"), 404, null);
        call(post(path + "/messages"), 404, Map.of("text", "Hidden"));
        token = null;
        call(get(PROJECTS), 401, null);
        call(post("/api/auth/login"), 401, Map.of("username", "admin", "password", "wrong"));
    }

    @Test
    void validatesInputsAndRollsBackEmptyFirstMessage() throws Exception {
        call(post(PROJECTS), 400, Map.of("name", "Outside", "projectPath", ".."));
        call(post(DISCUSSIONS), 400, Map.of("projectId", project, "title", "Title", "firstMessage", " "));
        call(post(DISCUSSIONS), 400, Map.of("projectId", project, "title", "Title", "maxRounds", 4));
        call(get(PROJECTS + "?size=101"), 400, null);
        assertEquals(0, call(get(DISCUSSIONS + "?projectId=" + project), 200, null).get("totalElements").asInt());
    }
    private JsonNode await(String path, String status) throws Exception {
        for (int i = 0; i < 100; i++) {
            var view = call(get(path), 200, null);
            if (view.get("status").asString().equals(status)) return view;
            Thread.sleep(30);
        }
        throw new AssertionError(call(get(path), 200, null).toString());
    }

    @Test
    void reachesConsensusThenWaitsForVersionedHumanApproval() throws Exception {
        var path = createDiscussion();
        call(post(path + "/start"), 202, null);
        var view = await(path, "WAITING_FOR_DECISION");
        assertTrue(view.get("consensus").asBoolean());
        assertEquals(6, agents.calls.get());
        assertEquals(6, view.get("runs").size());
        for (var run : view.get("runs")) {
            assertTrue(run.hasNonNull("finishedAt"));
            assertFalse(run.hasNonNull("error"));
        }
        assertEquals(7, call(get(path + "/messages"), 200, null).get("totalElements").asInt());
        call(post(path + "/decisions"), 409, Map.of("version", 0, "outcome", "APPROVE", "summary", "old"));
        var decision = Map.of("version", view.get("version").asLong(), "outcome", "APPROVE",
                "summary", "Use PostgreSQL", "risks", "Storage capacity");
        call(post(path + "/decisions"), 201, decision);
        call(post(path + "/decisions"), 409, decision);
        await(path, "RESOLVED");
        var adr = mvc.perform(get(path + "/adr.md").header("Authorization", "Bearer " + token))
                .andReturn().getResponse();
        assertEquals(200, adr.getStatus());
        assertTrue(adr.getContentAsString().contains("Use PostgreSQL"));
    }

    @Test
    void objectionsBlockConsensusAndRevisionKeepsHistory() throws Exception {
        var path = createDiscussion();
        agents.object = true;
        call(post(path + "/start"), 202, null);
        var view = await(path, "WAITING_FOR_DECISION");
        assertFalse(view.get("consensus").asBoolean());
        call(post(path + "/decisions"), 201, Map.of("version", view.get("version").asLong(),
                "outcome", "REVISE", "summary", "Consider risks"));
        await(path, "OPEN");
        call(put(path + "/participants"), 200, Map.of("agents", Set.of("CLAUDE")));
        call(post(path + "/start"), 202, null);
        var next = await(path, "WAITING_FOR_DECISION");
        assertEquals(2, next.get("cycle").asInt());
        call(post(path + "/decisions"), 201, Map.of("version", next.get("version").asLong(),
                "outcome", "REJECT", "summary", "Reject"));
        assertEquals(2, call(get(path + "/decisions"), 200, null).size());
    }

    @Test
    void failsOnceThenKeepsPartialAnswerOnResume() throws Exception {
        var path = createDiscussion();
        agents.failing = Set.of(AgentType.CODEX, AgentType.CLAUDE);
        call(post(path + "/start"), 202, null);
        await(path, "FAILED");
        agents.failing = Set.of(AgentType.CLAUDE);
        call(post(path + "/resume"), 202, null);
        var result = await(path, "WAITING_FOR_DECISION");
        assertFalse(result.get("consensus").asBoolean());
        assertEquals(4, agents.calls.get());
        assertTrue(call(get(path + "/messages"), 200, null).toString().contains("CODEX initial"));
    }

    @Test
    void checksBothLoginsWithoutAskingModels() throws Exception {
        var status = call(get("/api/v1/agents/status"), 200, null);
        assertEquals(2, status.size());
        assertTrue(status.at("/0/ready").asBoolean());
        assertTrue(status.at("/1/ready").asBoolean());
        assertEquals(0, agents.calls.get());
        token = null;
        call(get("/api/v1/agents/status"), 401, null);
    }

    @Test
    void publishesFirstAnswerWhileClaudeRunsAndRetriesOnlyMissingAnswer() throws Exception {
        var path = createDiscussion();
        agents.slowClaude = true;
        agents.entered = new CountDownLatch(1);
        agents.release = new CountDownLatch(1);
        agents.failing = Set.of(AgentType.CLAUDE);
        call(post(path + "/start"), 202, null);
        try {
            assertTrue(agents.entered.await(2, TimeUnit.SECONDS));
            for (int i = 0; i < 80; i++) {
                if (call(get(path + "/messages"), 200, null).get("totalElements").asInt() == 2) break;
                Thread.sleep(25);
            }
            var live = call(get(path), 200, null);
            assertEquals("IN_PROGRESS", live.get("status").asString());
            assertEquals("CODEX initial", call(get(path + "/messages"), 200, null).at("/content/1/text").asString());
            assertEquals(2, live.get("runs").size());
            for (var run : live.get("runs")) {
                assertTrue(run.get("startedAt").isString());
                assertEquals("CODEX".equals(run.get("agent").asString()), run.hasNonNull("finishedAt"));
            }
        } finally {
            agents.release.countDown();
        }
        var partial = await(path, "WAITING_FOR_DECISION");
        assertTrue(partial.get("runs").toString().contains("limit"));
        agents.failing = Set.of();
        call(post(path + "/resume"), 202, null);
        var complete = await(path, "WAITING_FOR_DECISION");
        assertTrue(complete.get("consensus").asBoolean());
        assertEquals(7, agents.calls.get());
        assertEquals(8, call(get(path + "/messages"), 200, null).get("totalElements").asInt());
        call(post(path + "/resume"), 409, null);
    }

    @Test
    void pauseResumeCancelDiscardsLateAnswersAndPreventsDuplicateStart() throws Exception {
        var path = createDiscussion();
        agents.entered = new CountDownLatch(2);
        agents.release = new CountDownLatch(1);
        call(post(path + "/start"), 202, null);
        assertTrue(agents.entered.await(2, TimeUnit.SECONDS));
        call(post(path + "/start"), 409, null);
        call(post(path + "/pause"), 200, null);
        call(post(path + "/messages"), 201, Map.of("text", "Change direction"));
        agents.entered = new CountDownLatch(2);
        call(post(path + "/resume"), 202, null);
        assertTrue(agents.entered.await(2, TimeUnit.SECONDS));
        call(post(path + "/cancel"), 200, null);
        agents.release.countDown();
        call(post(path + "/resume"), 409, null);
        await(path, "CANCELLED");
        assertEquals(2, call(get(path + "/messages"), 200, null).get("totalElements").asInt());
    }

    @Test
    void onlyOwnerGetsCommittedSocketEvents() throws Exception {
        var owner = mock(WebSocketSession.class);
        when(owner.getId()).thenReturn("first");
        when(owner.getPrincipal()).thenReturn(new JwtAuthenticationToken(decoder.decode(token)));
        var other = mock(WebSocketSession.class);
        when(other.getId()).thenReturn("second");
        users.save(new User("viewer", encoder.encode("local-test-password")));
        String admin = token;
        String viewer = login("viewer");
        token = admin;
        when(other.getPrincipal()).thenReturn(new JwtAuthenticationToken(decoder.decode(viewer)));
        socket.afterConnectionEstablished(owner);
        socket.afterConnectionEstablished(other);
        try {
            var path = createDiscussion();
            verify(owner).sendMessage(argThat(m -> m instanceof TextMessage text &&
                    text.getPayload().contains("discussion.created")));
            verify(other, never()).sendMessage(any());
            token = viewer;
            call(post(path + "/start"), 404, null);
            call(post(path + "/cancel"), 404, null);
            call(get(path + "/decisions"), 404, null);
            call(get(path + "/adr.md"), 404, null);
            assertEquals(0, agents.calls.get());
        } finally {
            socket.afterConnectionClosed(owner, CloseStatus.NORMAL);
            socket.afterConnectionClosed(other, CloseStatus.NORMAL);
        }
    }

    @Test
    void requiresQuestionAndLimitsConcurrentDiscussions() throws Exception {
        var empty = call(post(DISCUSSIONS), 201, Map.of("projectId", project, "title", "No question"));
        call(post(DISCUSSIONS + "/" + empty.get("id").asLong() + "/start"), 409, null);
        String a = createDiscussion(), b = createDiscussion(), c = createDiscussion();
        agents.entered = new CountDownLatch(4);
        agents.release = new CountDownLatch(1);
        try {
            call(post(a + "/start"), 202, null);
            call(post(b + "/start"), 202, null);
            assertTrue(agents.entered.await(3, TimeUnit.SECONDS));
            call(post(c + "/start"), 409, null);
            call(post(a + "/cancel"), 200, null);
            call(post(b + "/cancel"), 200, null);
        } finally {
            agents.release.countDown();
        }
        assertEquals(4, agents.calls.get());
    }

    @Test
    void recoversInterruptedDiscussionWithoutStartingAnotherCli() throws Exception {
        var path = createDiscussion();
        long id = call(get(path), 200, null).get("id").asLong();
        var d = discussions.findById(id).orElseThrow();
        d.start();
        discussions.saveAndFlush(d);
        rounds.recover();
        rounds.recover();
        await(path, "PAUSED");
        assertEquals(2, call(get(path + "/messages"), 200, null).get("totalElements").asInt());
        assertEquals(0, agents.calls.get());
    }
}
