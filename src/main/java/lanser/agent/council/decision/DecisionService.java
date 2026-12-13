package lanser.agent.council.decision;

import jakarta.validation.constraints.*;
import lanser.agent.council.entity.Message;
import lanser.agent.council.repo.DiscussionRepository;
import lanser.agent.council.repo.MessageRepository;
import lanser.agent.council.repo.UserRepository;
import lanser.agent.council.shared.Conflict;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import lanser.agent.council.realtime.DiscussionEvent;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

import static lanser.agent.council.enums.DiscussionStatus.*;

@Service
@Transactional(readOnly = true)
public class DecisionService {
    public record Request(@NotNull Decision.Outcome outcome, @NotBlank @Size(max = 12000) String summary,
                          @Size(max = 12000) String risks, @Size(max = 12000) String alternatives,
                          @NotNull @PositiveOrZero Long version) {}
    public record View(long id, int cycle, Decision.Outcome outcome, String summary,
                       String risks, String alternatives, Instant createdAt) {}

    private final DiscussionRepository discussions;
    private final ApplicationEventPublisher events;
    private final DecisionRepository decisions;
    private final MessageRepository messages;
    private final UserRepository users;

    DecisionService(DiscussionRepository discussions, ApplicationEventPublisher events, DecisionRepository decisions,
                    MessageRepository messages, UserRepository users) {
        this.discussions = discussions;
        this.events = events;
        this.decisions = decisions;
        this.messages = messages;
        this.users = users;
    }

    @Transactional
    public View decide(long owner, long id, Request request) {
        var d = discussions.findLockedByIdAndProjectOwnerId(id, owner).orElseThrow();
        if (request.version() != d.getVersion()) throw new Conflict("Обновите версию обсуждения");
        d.decide(switch (request.outcome()) {
            case APPROVE -> RESOLVED;
            case REJECT -> REJECTED;
            case REVISE -> OPEN;
        });
        if (request.outcome() == Decision.Outcome.REVISE) {
            messages.save(Message.question(d, users.getReferenceById(owner), request.summary()));
        }
        discussions.flush();
        events.publishEvent(DiscussionEvent.of(owner, d, "decision.recorded"));
        return decisions.save(new Decision(d, request)).view();
    }

    public List<View> history(long owner, long id) {
        discussions.findByIdAndProjectOwnerId(id, owner).orElseThrow();
        return decisions.findByDiscussionIdOrderByCycleAsc(id).stream().map(Decision::view).toList();
    }

    public String markdown(long owner, long id) {
        var d = discussions.findByIdAndProjectOwnerId(id, owner).orElseThrow();
        var markdown = new StringBuilder("# ADR ").append(id).append(" — ").append(d.getTitle()).append("\n");
        for (var item : decisions.findByDiscussionIdOrderByCycleAsc(id)) {
            var v = item.view();
            markdown.append("\n## Версия ").append(v.cycle()).append(" · ").append(v.outcome())
                    .append("\n\n").append(v.createdAt()).append("\n\n").append(v.summary()).append("\n");
            if (v.risks() != null) markdown.append("\n### Риски\n\n").append(v.risks()).append("\n");
            if (v.alternatives() != null) markdown.append("\n### Альтернативы\n\n").append(v.alternatives()).append("\n");
        }
        return markdown.toString();
    }
}
