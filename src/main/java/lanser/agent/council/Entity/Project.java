package lanser.agent.council.Entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "projects")
public class Project {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "project_path", nullable = false)
    private String projectPath;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;


    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getProjectPath() {
        return projectPath;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}