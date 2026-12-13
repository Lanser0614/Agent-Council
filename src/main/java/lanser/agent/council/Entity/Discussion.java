package lanser.agent.council.Entity;
import jakarta.persistence.*;
import lanser.agent.council.Enum.DiscussionStatus;

import java.time.Instant;



@Entity
@Table(name = "discussions")
class Discussion {
    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private Long id;


    @Column(name = "title", nullable = false, updatable = false)
    private String title;

    @Column(name = "status", nullable = false, updatable = false)
    private DiscussionStatus status;


    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant created_at;

    @Column(name = "updated_at", nullable = false, updatable = false)
    private Instant updated_at;

    public Long getId() {
        return id;
    }


    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "project_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_discussions_project")
    )
    private Project project;


    public Discussion(String title, Project project) {
        this.title = title;
        this.project = project;
    }


    public Project getProject() {
        return project;
    }

    public void setTitle(String title) {
        this.title = title;
    }
}