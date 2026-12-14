package lanser.agent.council.entity;

import jakarta.persistence.*;
import lanser.agent.council.agent.AgentType;
import lanser.agent.council.enums.DiscussionStatus;
import lanser.agent.council.shared.Conflict;
import org.hibernate.annotations.BatchSize;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

import static lanser.agent.council.enums.DiscussionStatus.*;

@Entity
@Table(name = "discussions")
public class Discussion {
    @Id @GeneratedValue
    private Long id;
    @Version
    private long version;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Project project;
    @Column(nullable = false)
    private String title;
    @Enumerated(EnumType.ORDINAL)
    private DiscussionStatus status = OPEN;
    @ElementCollection
    @CollectionTable(name = "participants", joinColumns = @JoinColumn(name = "discussion_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "agent", length = 32)
    @BatchSize(size = 50)
    private Set<AgentType> agents;
    private int maxRounds;
    private int roundNumber;
    private int cycle;
    private boolean consensus;
    private boolean meet;
    @Column(updatable = false)
    private Instant createdAt = Instant.now();
    private Instant updatedAt = createdAt;

    protected Discussion() {}

    public Discussion(String title, Project project, Set<AgentType> agents, int maxRounds, boolean meet) {
        this.meet = meet;
        this.title = title;
        this.project = project;
        this.agents = meet ? EnumSet.allOf(AgentType.class) : EnumSet.copyOf(agents);
        this.maxRounds = meet ? 2 : maxRounds;
    }

    private void require(DiscussionStatus first, DiscussionStatus... others) {
        if (!EnumSet.of(first, others).contains(status)) {
            throw new Conflict("Действие недоступно в статусе " + status);
        }
    }

    public void changeParticipants(Set<AgentType> participants) {
        require(OPEN);
        if (meet) throw new Conflict("Состав Meet фиксирован");
        agents.clear();
        agents.addAll(participants);
        updatedAt = Instant.now();
    }

    public boolean isMeet() { return meet; }

    public Set<AgentType> speakers() {
        if (!meet) return getAgents();
        return Set.of(roundNumber == 1 ? AgentType.CODEX : AgentType.CLAUDE);
    }

    public void nextTurn(int expectedCycle) {
        if (!meet || cycle != expectedCycle) throw new Conflict("Обновите встречу перед отправкой");
        require(OPEN, IN_PROGRESS, WAITING_FOR_DECISION, PAUSED, FAILED);
        roundNumber = 0;
        status = OPEN;
    }

    public void addQuestion() {
        require(OPEN, PAUSED);
        updatedAt = Instant.now();
    }

    public void start() {
        require(OPEN);
        cycle++;
        roundNumber = 1;
        consensus = false;
        status = IN_PROGRESS;
    }

    public void pause() {
        require(IN_PROGRESS);
        status = PAUSED;
    }

    public void resume(int answers) {
        if (!meet && answers > 0 && answers < agents.size()) require(PAUSED, FAILED, WAITING_FOR_DECISION);
        else require(PAUSED, FAILED);
        status = IN_PROGRESS;
    }

    public void cancel() {
        require(OPEN, IN_PROGRESS, PAUSED, FAILED, WAITING_FOR_DECISION);
        status = meet ? ENDED : CANCELLED;
    }

    public void finishRound(boolean agreed, boolean partial) {
        require(IN_PROGRESS);
        consensus = agreed;
        if (agreed || partial || roundNumber == maxRounds || agents.size() == 1) {
            status = WAITING_FOR_DECISION;
        } else {
            roundNumber++;
        }
    }

    public void fail() {
        require(IN_PROGRESS);
        status = FAILED;
    }

    public void decide(DiscussionStatus next) {
        require(WAITING_FOR_DECISION);
        if (next != OPEN && next != RESOLVED && next != REJECTED) {
            throw new Conflict("Некорректный результат обсуждения");
        }
        status = next;
        if (next == OPEN) {
            consensus = false;
            roundNumber = 0;
        }
    }

    @PreUpdate
    void touch() { updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public Project getProject() { return project; }
    public String getTitle() { return title; }
    public DiscussionStatus getStatus() { return status; }
    public Set<AgentType> getAgents() { return Set.copyOf(agents); }
    public int getRoundNumber() { return roundNumber; }
    public int getMaxRounds() { return maxRounds; }
    public int getCycle() { return cycle; }
    public boolean isConsensus() { return consensus; }
    public long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
