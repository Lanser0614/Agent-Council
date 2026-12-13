package lanser.agent.council.orchestration;

import lanser.agent.council.agent.AgentType;
import lanser.agent.council.discussion.CouncilApi.DiscussionView;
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

import java.util.Map;

import static lanser.agent.council.enums.DiscussionStatus.*;

@Service
@Transactional
public class RoundStore {
    record Reply(String text, boolean successful) {}

    private final DiscussionRepository discussions;
    private final ApplicationEventPublisher events;
    private final MessageRepository messages;
    private final ProjectPaths paths;
    private final ObjectMapper json;

    RoundStore(DiscussionRepository discussions, ApplicationEventPublisher events, MessageRepository messages,
               ProjectPaths paths, ObjectMapper json) {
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
            d.pause();
            messages.save(Message.system(d, "Выполнение прервано перезапуском. Можно продолжить текущий раунд."));
        }
    }

    private Discussion lock(long owner, long id) {
        return discussions.findLockedByIdAndProjectOwnerId(id, owner).orElseThrow();
    }

    public DiscussionView begin(long owner, long id, boolean resume, boolean atCapacity) {
        var d = lock(owner, id);
        if (atCapacity) throw new Conflict("Уже запущены два обсуждения");
        if (!messages.existsByDiscussionIdAndAuthorType(id, MessageAuthorType.USER)) {
            throw new Conflict("Сначала добавьте вопрос");
        }
        paths.resolve(d.getProject().getProjectPath());
        if (resume) d.resume();
        else d.start();
        discussions.flush();
        events.publishEvent(DiscussionEvent.of(owner, d, resume ? "discussion.resumed" : "discussion.started"));
        return DiscussionView.from(d);
    }

    public DiscussionView stop(long owner, long id, boolean cancel) {
        var d = lock(owner, id);
        if (cancel) d.cancel();
        else d.pause();
        discussions.flush();
        events.publishEvent(DiscussionEvent.of(owner, d, cancel ? "discussion.cancelled" : "discussion.paused"));
        return DiscussionView.from(d);
    }

    @Transactional(readOnly = true)
    public Round snapshot(long owner, long id, long version) {
        var d = discussions.findByIdAndProjectOwnerId(id, owner).orElseThrow();
        if (d.getStatus() != IN_PROGRESS || d.getVersion() != version) return null;
        return Round.snapshot(d, messages.findTop20ByDiscussionIdOrderByIdDesc(id));
    }

    public DiscussionView finish(long owner, long id, Round round, Map<AgentType, Reply> replies) {
        var d = lock(owner, id);
        if (d.getStatus() != IN_PROGRESS || d.getVersion() != round.version()) {
            return DiscussionView.from(d);
        }
        int successes = 0;
        for (var entry : replies.entrySet()) {
            var reply = entry.getValue();
            if (reply.successful()) {
                messages.save(Message.answer(d, entry.getKey(), reply.text()));
                successes++;
            } else {
                messages.save(Message.system(d, entry.getKey() + ": " + reply.text()));
            }
        }
        if (successes == 0) {
            d.fail();
        } else {
            boolean partial = successes != d.getAgents().size();
            boolean agreed = !partial && successes == 2
                    && replies.values().stream().allMatch(reply -> round.agrees(reply.text(), json));
            d.finishRound(agreed, partial);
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
            d.fail();
            discussions.flush();
            events.publishEvent(DiscussionEvent.of(owner, d, "discussion.failed"));
            messages.save(Message.system(d, "Раунд прерван. Проверьте доступ к проекту и агентам."));
        }
    }
}
