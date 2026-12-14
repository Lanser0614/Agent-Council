package lanser.agent.council.orchestration;

import lanser.agent.council.agent.AgentType;
import lanser.agent.council.discussion.CouncilApi.MeetTurn;
import lanser.agent.council.repo.UserRepository;
import lanser.agent.council.discussion.CouncilApi.DiscussionView;
import lanser.agent.council.entity.AgentRun;
import lanser.agent.council.repo.AgentRunRepository;
import lanser.agent.council.entity.Discussion;
import lanser.agent.council.entity.Message;
import lanser.agent.council.enums.MessageAuthorType;
import lanser.agent.council.project.ProjectPaths;
import lanser.agent.council.repo.DiscussionRepository;
import lanser.agent.council.repo.MessageRepository;
import lanser.agent.council.shared.Conflict;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import lanser.agent.council.realtime.DiscussionEvent;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import lanser.agent.council.instructions.AgentConfig;
import java.util.stream.Collectors;

import static lanser.agent.council.enums.DiscussionStatus.*;

@Service
@Transactional
public class RoundStore {
    record Start(DiscussionView view, AgentConfig.Context instructions) {}
    record Reply(String text, boolean successful) {}

    private final DiscussionRepository discussions;
    private final ApplicationEventPublisher events;
    private final MessageRepository messages;
    private final ProjectPaths paths;
    private final ObjectMapper json;
    private final AgentRunRepository runs;
    private final AgentConfig config;
    private final UserRepository users;

    RoundStore(DiscussionRepository discussions, ApplicationEventPublisher events, MessageRepository messages,
               ProjectPaths paths, ObjectMapper json, AgentRunRepository runs, AgentConfig config, UserRepository users) {
        this.users = users;
        this.config = config;
        this.runs = runs;
        this.discussions = discussions;
        this.events = events;
        this.messages = messages;
        this.paths = paths;
        this.json = json;
    }

    // One local application instance owns all CLI processes. Never bill a replay on startup.
    @EventListener(ApplicationReadyEvent.class)
    public void recover() {
        for (var d : discussions.findByStatus(IN_PROGRESS)) {
            interrupt(d);
            d.pause();
            messages.save(Message.system(d, "Выполнение прервано перезапуском. Можно продолжить текущий раунд."));
        }
    }

    private Discussion lock(long owner, long id) {
        return discussions.findLockedByIdAndProjectOwnerId(id, owner).orElseThrow();
    }

    public Start begin(long owner, long id, boolean resume, boolean atCapacity, MeetTurn turn) {
        var d = lock(owner, id);
        if (atCapacity) throw new Conflict("Уже запущены два обсуждения");
        if (turn != null) {
            interrupt(d);
            d.nextTurn(turn.cycle());
            messages.save(Message.question(d, users.getReferenceById(owner), turn.text().strip()));
        }
        if (!messages.existsByDiscussionIdAndAuthorType(id, MessageAuthorType.USER)) {
            throw new Conflict("Сначала добавьте вопрос");
        }
        var project = d.getProject();
        var directory = paths.resolve(project.getProjectPath());
        // Draft questions precede the cycle increment. Paused follow-ups belong to the running cycle.
        int firstCycle = resume ? d.getCycle() - 1 : d.getCycle();
        int questionCycle = d.isMeet() ? firstCycle + 1 : firstCycle;
        var questions = messages.findTop20ByDiscussionIdAndAuthorTypeNotOrderByIdDesc(id, MessageAuthorType.SYSTEM)
                .stream().filter(m -> m.getAuthorType() == MessageAuthorType.USER && m.getCycle() >= questionCycle)
                .map(Message::getText).collect(Collectors.joining("\n"));
        var instructions = config.prepare(directory, project.getAgentSettings(), d.getTitle() + "\n" + questions);
        var saved = resume ? answers(d) : List.<Message>of();
        if (resume) d.resume(saved.size());
        else d.start();
        schedule(d, saved, instructions.skills());
        discussions.flush();
        events.publishEvent(DiscussionEvent.of(owner, d, resume ? "discussion.resumed" : "discussion.started"));
        return new Start(DiscussionView.from(d), instructions);
    }

    public DiscussionView stop(long owner, long id, boolean cancel) {
        var d = lock(owner, id);
        interrupt(d);
        if (cancel) d.cancel();
        else d.pause();
        discussions.flush();
        events.publishEvent(DiscussionEvent.of(owner, d, cancel ? "discussion.cancelled" : "discussion.paused"));
        return DiscussionView.from(d);
    }

    private List<Message> answers(Discussion d) {
        return messages.findByDiscussionIdAndCycleAndRoundNumberAndAuthorType(
                d.getId(), d.getCycle(), d.getRoundNumber(), MessageAuthorType.AGENT);
    }

    private void schedule(Discussion d, List<Message> saved, List<String> skills) {
        var existing = runs.current(d);
        for (var agent : d.speakers()) {
            // Includes partial rounds completed before run tracking was introduced.
            if (saved.stream().anyMatch(answer -> answer.getAgent() == agent)) continue;
            var run = existing.stream().filter(r -> r.getAgent() == agent).findFirst();
            if (run.isEmpty()) {
                runs.save(new AgentRun(d, agent, skills));
            } else {
                run.get().restart(skills);
            }
        }
    }

    private void interrupt(Discussion d) {
        for (var run : runs.current(d)) {
            if (run.getFinishedAt() == null) run.finish("Запрос остановлен");
        }
    }

    @Transactional(readOnly = true)
    public Round snapshot(long owner, long id, long version) {
        var d = discussions.findByIdAndProjectOwnerId(id, owner).orElseThrow();
        if (d.getStatus() != IN_PROGRESS || d.getVersion() != version) return null;
        var context = messages.findTop20ByDiscussionIdAndAuthorTypeNotOrderByIdDesc(id, MessageAuthorType.SYSTEM);
        return Round.snapshot(d, context, answers(d));
    }

    public void recordReply(long owner, long id, Round round, AgentType agent, Reply reply) {
        var d = lock(owner, id);
        if (d.getStatus() != IN_PROGRESS || d.getVersion() != round.version()) return;
        var run = runs.current(d).stream().filter(r -> r.getAgent() == agent).findFirst().orElseThrow();
        if (run.getFinishedAt() != null) return;
        run.finish(reply.successful() ? null : reply.text());
        messages.save(reply.successful() ? Message.answer(d, agent, reply.text())
                : Message.system(d, agent + ": " + reply.text()));
        events.publishEvent(DiscussionEvent.of(owner, d, reply.successful() ? "agent.completed" : "agent.failed"));
    }

    public DiscussionView finish(long owner, long id, Round round, List<String> skills) {
        var d = lock(owner, id);
        if (d.getStatus() != IN_PROGRESS || d.getVersion() != round.version()) {
            return DiscussionView.from(d);
        }
        var replies = answers(d);
        int successes = replies.size();
        if (successes == 0) {
            d.fail();
        } else {
            boolean partial = successes != d.speakers().size();
            boolean agreed = !partial && successes == 2
                    && replies.stream().allMatch(reply -> round.agrees(reply.getText(), json));
            d.finishRound(agreed, partial);
            if (d.getStatus() == IN_PROGRESS) schedule(d, List.of(), skills);
        }
        discussions.flush();
        events.publishEvent(DiscussionEvent.of(owner, d, switch (d.getStatus()) {
            case FAILED -> "discussion.failed";
            case WAITING_FOR_DECISION -> d.isConsensus() ? "consensus.reached" : "decision.required";
            default -> "round.completed";
        }));
        return DiscussionView.from(d);
    }

    public void fail(long owner, long id, long version) {
        var d = lock(owner, id);
        if (d.getStatus() == IN_PROGRESS && d.getVersion() == version) {
            interrupt(d);
            d.fail();
            discussions.flush();
            events.publishEvent(DiscussionEvent.of(owner, d, "discussion.failed"));
            messages.save(Message.system(d, "Раунд прерван. Проверьте доступ к проекту и агентам."));
        }
    }
}
