package lanser.agent.council.Entity;

import jakarta.persistence.*;
import lanser.agent.council.Enum.MessageAuthorType;

import java.time.Instant;

@Entity
@Table(name = "messages")
public class Message {
    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private Long id;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    @ManyToOne
    @JoinColumn(name = "discussion_id")
    private Discussion discussion;

    @Column(name = "author_type", nullable = false, updatable = false)
    private MessageAuthorType author_type;


    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user;

    @Column(name = "text", nullable = false, updatable = false)
    private String text;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant created_at;

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }
}
