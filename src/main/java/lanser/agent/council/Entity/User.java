package lanser.agent.council.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "users")
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private Long id;

    public Long getId() {
        return id;
    }

    @Column(name = "username", nullable = false, unique = true )
    private String username;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;


    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected User() {}
    public User(String username, String passwordHash) { this.username = username; this.passwordHash = passwordHash; }

    @PrePersist
    protected void beforeInsert() {
        if (createdAt == null) { createdAt = Instant.now(); }
        updatedAt = createdAt;
    }

    @PreUpdate
    protected void beforeUpdate() { updatedAt = Instant.now(); }


    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }
}
