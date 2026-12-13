package lanser.agent.council.agent;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static lanser.agent.council.agent.ClaudeCodeCli.AuthMode.*;
import static org.junit.jupiter.api.Assertions.*;

@DisabledOnOs(OS.WINDOWS)
class ClaudeCodeCliTest {
    private static final String LOGIN = """
            {"loggedIn":true,"authMethod":"claude.ai","apiProvider":"firstParty","subscriptionType":"max"}
            """;

    @TempDir Path project;
    private Path executable;
    private ClaudeCodeCli cli;

    @BeforeEach
    void setUp() throws IOException {
        executable = Files.writeString(project.resolve("fake claude"), """
                #!/bin/sh
                set -eu
                echo "$*" >> args
                case "$*" in
                  *"--bare"*) test "$ANTHROPIC_API_KEY" = "example-test-key" || exit 2 ;;
                  *) test -z "${ANTHROPIC_API_KEY+x}" || exit 2 ;;
                esac
                if env | grep -Eq '^(ANTHROPIC_AUTH_TOKEN|ANTHROPIC_BASE_URL|CLAUDE_CODE_USE_|CLAUDE_CODE_OAUTH_TOKEN=)'; then exit 2; fi
                case "$*" in
                  "--version") echo "Claude Code"; exit 0 ;;
                  *"auth status --json"*) cat login; exit 0 ;;
                  *"--print"*) cat > prompt ;;
                  *) exit 3 ;;
                esac
                if test -f delay; then exec sleep 10; fi
                cat response
                """);
        assertTrue(executable.toFile().setExecutable(true));
        Files.writeString(project.resolve("login"), LOGIN);
        Files.writeString(project.resolve("response"), """
                {"type":"result","subtype":"success","is_error":false,"result":"Готово"}
                """);
        cli = new ClaudeCodeCli(JsonMapper.builder().build(), executable.toString(), Duration.ofSeconds(3),
                SUBSCRIPTION, "unused-key");
    }

    private ClaudeCodeCli usingKey(String key) {
        return new ClaudeCodeCli(JsonMapper.builder().build(), executable.toString(), Duration.ofSeconds(3),
                API_KEY, key);
    }

    @Test
    void apiKeyUsesOnlyChildEnvironmentAndNeverChecksSubscription() throws IOException {
        Files.delete(project.resolve("login"));
        assertEquals("Готово", usingKey("example-test-key").execute(project, "Вопрос"));
        var calls = Files.readAllLines(project.resolve("args"));
        assertEquals(1, calls.size());
        String command = calls.getFirst();
        assertTrue(command.contains("--bare"));
        assertTrue(command.contains("--safe-mode --restricted --strict-mcp-config"));
        assertTrue(command.contains("--tools Read,Grep,Glob"));
        assertFalse(command.contains("forceLoginMethod"));
        assertFalse(command.contains("example-test-key"));
        assertEquals("Вопрос", Files.readString(project.resolve("prompt")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void missingApiKeyRejectsRequestBeforeStartingCli(String key) {
        var error = assertThrows(IllegalStateException.class, () -> usingKey(key).execute(project, "private"));
        assertTrue(error.getMessage().contains("ANTHROPIC_API_KEY"));
        assertFalse(Files.exists(project.resolve("args")));
    }

    @Test
    void apiErrorNeverFallsBackToLoginOrExposesKey() throws IOException {
        Files.writeString(project.resolve("response"), """
                {"is_error":true,"subtype":"success","result":"example-test-key"}
                """);
        var error = assertThrows(IllegalStateException.class,
                () -> usingKey("example-test-key").execute(project, "question"));
        assertTrue(error.getMessage().contains("Anthropic API"));
        assertFalse(error.getMessage().contains("example-test-key"));
        assertEquals(1, Files.readAllLines(project.resolve("args")).size());
    }

    @Test
    void checksAvailabilityWithoutRunningModelOrPassingTheKey() throws IOException {
        assertTrue(cli.check(project).contains("Claude.ai"));
        var status = usingKey("example-test-key").check(project);
        assertTrue(status.contains("Ключ Anthropic задан"));
        assertFalse(status.contains("example-test-key"));
        assertThrows(IllegalStateException.class, () -> usingKey("").check(project));
        var calls = Files.readAllLines(project.resolve("args"));
        assertEquals(2, calls.size());
        assertEquals("--version", calls.getLast());
        assertFalse(Files.exists(project.resolve("prompt")));
    }

    @Test
    void redactsKeyEchoedInSuccessfulResult() throws IOException {
        Files.writeString(project.resolve("response"), """
                {"is_error":false,"subtype":"success","result":"key example-test-key"}
                """);
        assertEquals("key [скрыто]", usingKey("example-test-key").execute(project, "question"));
    }

    @Test
    void checksLocalLoginBeforeEveryRequestAndSendsPromptViaStdin() throws IOException {
        String prompt = "--help $(touch x)\nПривет!";
        assertEquals("Готово", cli.execute(project, prompt));
        assertEquals(prompt, Files.readString(project.resolve("prompt")));
        var calls = Files.readAllLines(project.resolve("args"));
        assertEquals(2, calls.size());
        assertTrue(calls.getFirst().endsWith("auth status --json"));
        assertTrue(calls.getLast().contains("--print --output-format json"));
        for (String call : calls) {
            assertTrue(call.contains("--safe-mode --restricted --strict-mcp-config"));
            assertTrue(call.contains("forceLoginMethod"));
            assertFalse(call.contains("--bare"));
            assertFalse(call.contains("--help"));
        }

        Files.writeString(project.resolve("login"), "{\"loggedIn\":false}");
        assertThrows(IllegalStateException.class, () -> cli.execute(project, "private"));
        assertEquals(prompt, Files.readString(project.resolve("prompt")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"loggedIn\":false", "\"authMethod\":\"api_key\"",
            "\"apiProvider\":\"bedrock\"", "\"subscriptionType\":null",
            "\"subscriptionType\":\"free\"", "\"apiKeySource\":\"apiKeyHelper\""})
    void rejectsUnverifiedSubscriptions(String change) throws IOException {
        var json = JsonMapper.builder().build();
        var auth = json.readValue(LOGIN, ObjectNode.class);
        auth.setAll(json.readValue("{" + change + "}", ObjectNode.class));
        Files.writeString(project.resolve("login"), auth.toString());
        var error = assertThrows(IllegalStateException.class, () -> cli.execute(project, "private"));
        assertTrue(error.getMessage().contains("claude auth login --claudeai"));
        assertFalse(Files.exists(project.resolve("prompt")));
    }

    @Test
    void refusesInvalidStatusWithoutDisclosingIt() throws IOException {
        Files.writeString(project.resolve("login"), "private invalid JSON");
        var error = assertThrows(IllegalStateException.class, () -> cli.execute(project, "test"));
        assertFalse(error.getMessage().contains("private"));
        assertNull(error.getCause());
        assertFalse(Files.exists(project.resolve("prompt")));
    }

    @Test
    void neverRetriesOrExposesRawError() throws IOException {
        Files.writeString(project.resolve("response"), """
                {"is_error":true,"subtype":"success","result":"private information"}
                """);
        var error = assertThrows(IllegalStateException.class, () -> cli.execute(project, "private"));
        assertFalse(error.getMessage().contains("private"));
        assertEquals(2, Files.readAllLines(project.resolve("args")).size());
    }

    @Test
    void stopsSlowProcess() throws IOException {
        Files.createFile(project.resolve("delay"));
        var slow = new ClaudeCodeCli(JsonMapper.builder().build(), executable.toString(), Duration.ofMillis(200),
                SUBSCRIPTION, "");
        assertTimeout(Duration.ofSeconds(4), () -> {
            var error = assertThrows(IllegalStateException.class, () -> slow.execute(project, "test"));
            assertTrue(error.getMessage().contains("Истекло время"));
        });
    }
}
