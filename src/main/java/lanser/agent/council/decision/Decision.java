package lanser.agent.council.decision;

import jakarta.persistence.*;
import lanser.agent.council.entity.Discussion;

import java.time.Instant;

@Entity
@Table(name = "decisions")
class Decision {
    enum Outcome { APPROVE, REJECT, REVISE }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private long discussionId;
    private int cycle;
    @Enumerated(EnumType.STRING)
    private Outcome outcome;
    @Column(columnDefinition = "text")
    private String summary;
    @Column(columnDefinition = "text")
    private String risks;
    @Column(columnDefinition = "text")
    private String alternatives;
    private Instant createdAt = Instant.now();

    protected Decision() {}

    Decision(Discussion discussion, DecisionService.Request request) {
        discussionId = discussion.getId();
        cycle = discussion.getCycle();
        outcome = request.outcome();
        summary = request.summary();
        risks = request.risks();
        alternatives = request.alternatives();
    }

    DecisionService.View view() {
        return new DecisionService.View(id, cycle, outcome, summary, risks, alternatives, createdAt);
    }
}
