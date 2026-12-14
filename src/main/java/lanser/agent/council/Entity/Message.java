package lanser.agent.council.entity;

import jakarta.persistence.*;
import lanser.agent.council.agent.AgentType;
import lanser.agent.council.enums.MessageAuthorType;

import java.time.Instant;

@Entity
@Table(name = "messages")
public class Message {
    @Id @GeneratedValue
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Discussion discussion;
    @Enumerated(EnumType.ORDINAL)
    private MessageAuthorType authorType;
    @ManyToOne(fetch = FetchType.LAZY)
    private User user;
    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private AgentType agent;
    private int roundNumber;
    private int cycle;
    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String text;
    private Instant createdAt = Instant.now();

    protected Message() {}

    private Message(Discussion discussion, MessageAuthorType type, String text) {
        this.discussion = discussion;
        this.roundNumber = discussion.getRoundNumber();
        this.cycle = discussion.getCycle();
        this.authorType = type;
        this.text = text;
    }

    public static Message question(Discussion discussion, User user, String text) {
        discussion.addQuestion();
        var question = new Message(discussion, MessageAuthorType.USER, text);
        // The user opens a Meet turn before the runner advances the cycle.
        if (discussion.isMeet() && discussion.getRoundNumber() == 0) question.cycle++;
        question.user = user;
        return question;
    }

    public static Message answer(Discussion discussion, AgentType agent, String text) {
        var answer = new Message(discussion, MessageAuthorType.AGENT, text);
        answer.agent = agent;
        return answer;
    }

    public static Message system(Discussion discussion, String text) {
        return new Message(discussion, MessageAuthorType.SYSTEM, text);
    }

    public Long getId() { return id; }
    public MessageAuthorType getAuthorType() { return authorType; }
    public AgentType getAgent() { return agent; }
    public int getRoundNumber() { return roundNumber; }
    public int getCycle() { return cycle; }
    public String getText() { return text; }
    public Instant getCreatedAt() { return createdAt; }
}
