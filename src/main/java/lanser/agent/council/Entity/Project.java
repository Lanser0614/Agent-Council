package lanser.agent.council.entity;

import jakarta.persistence.*;
import lanser.agent.council.instructions.AgentSettings;

import java.time.Instant;

@Entity
@Table(name = "projects")
public class Project {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "project_path")
    private String projectPath;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;


    @Column(name = "owner_id", updatable = false)
    private Long ownerId;

    @Embedded
    private AgentSettings agentSettings;

    public AgentSettings getAgentSettings() { return agentSettings; }
    public void setAgentSettings(AgentSettings settings) { agentSettings = settings; }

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

    protected Project() {}
    public Project(Long ownerId, String name, String projectPath, AgentSettings settings) {
        this.agentSettings = settings;
        this.ownerId = ownerId;
        this.name = name;
        this.projectPath = projectPath;
    }

    @PrePersist
    protected void beforeInsert() {
        if (createdAt == null) { createdAt = Instant.now(); }
    }
}
