package lanser.agent.council.entity;

import jakarta.persistence.*;
import lanser.agent.council.agent.AgentType;

import java.time.Instant;
import java.util.List;
import lanser.agent.council.instructions.AgentSettings;

// Latest attempt for a participant in one round. Messages retain previous errors.
@Entity
@Table(name = "agent_runs")
public class AgentRun {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private long discussionId;
    private int cycle;
    private int roundNumber;
    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private AgentType agent;
    private Instant startedAt = Instant.now();
    private Instant finishedAt;
    @Column(columnDefinition = "text")
    private String error;
    @Convert(converter = AgentSettings.Names.class)
    @Column(columnDefinition = "text")
    private List<String> skillNames;

    protected AgentRun() {}

    public AgentRun(Discussion discussion, AgentType agent, List<String> skills) {
        this.skillNames = skills;
        this.discussionId = discussion.getId();
        this.cycle = discussion.getCycle();
        this.roundNumber = discussion.getRoundNumber();
        this.agent = agent;
    }

    public void restart(List<String> skills) {
        this.skillNames = skills;
        startedAt = Instant.now();
        finishedAt = null;
        error = null;
    }

    public void finish(String error) {
        this.finishedAt = Instant.now();
        this.error = error;
    }

    public List<String> getSkillNames() { return skillNames; }
    public int getRoundNumber() { return roundNumber; }
    public AgentType getAgent() { return agent; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
    public String getError() { return error; }
}
