package lanser.agent.council.discussion;

import jakarta.validation.constraints.*;
import lanser.agent.council.agent.AgentType;
import lanser.agent.council.entity.AgentRun;
import lanser.agent.council.entity.Discussion;
import lanser.agent.council.entity.Message;
import lanser.agent.council.entity.Project;
import lanser.agent.council.enums.DiscussionStatus;
import lanser.agent.council.enums.MessageAuthorType;
import org.springframework.data.domain.Page;

import java.time.Instant;
import java.util.List;
import java.util.Set;

public final class CouncilApi {
    private CouncilApi() {}

    public record NewProject(@NotBlank @Size(max = 200) String name,
                             @NotBlank @Size(max = 255) String projectPath) {}

    public record NewDiscussion(@NotNull @Positive Long projectId,
                                @NotBlank @Size(max = 255) String title,
                                @Size(max = 12000) String firstMessage,
                                @Size(min = 1, max = 2) Set<@NotNull AgentType> agents,
                                @Min(1) @Max(3) Integer maxRounds, Boolean meet) {}

    public record MeetTurn(@NotBlank @Size(max = 12000) String text,
                           @NotNull @PositiveOrZero Integer cycle) {}

    public record Participants(@NotEmpty @Size(max = 2) Set<@NotNull AgentType> agents) {}
    public record Question(@NotBlank @Size(max = 12000) String text) {}

    public record ProjectView(long id, String name, String projectPath, Instant createdAt) {
        static ProjectView from(Project p) {
            return new ProjectView(p.getId(), p.getName(), p.getProjectPath(), p.getCreatedAt());
        }
    }

    public record RunView(AgentType agent, int roundNumber, Instant startedAt, Instant finishedAt, String error,
                          List<String> skills) {
        static RunView from(AgentRun run) {
            return new RunView(run.getAgent(), run.getRoundNumber(), run.getStartedAt(), run.getFinishedAt(),
                    run.getError(), run.getSkillNames());
        }
    }

    public record DiscussionView(long id, long projectId, String title, DiscussionStatus status,
                                 Set<AgentType> agents, int roundNumber, int maxRounds, int cycle,
                                 boolean consensus, long version, Instant createdAt, Instant updatedAt,
                                 List<RunView> runs, boolean meet) {
        public static DiscussionView from(Discussion d) {
            return from(d, List.of());
        }

        static DiscussionView from(Discussion d, List<AgentRun> runs) {
            return new DiscussionView(d.getId(), d.getProject().getId(), d.getTitle(), d.getStatus(),
                    d.getAgents(), d.getRoundNumber(), d.getMaxRounds(), d.getCycle(), d.isConsensus(),
                    d.getVersion(), d.getCreatedAt(), d.getUpdatedAt(), runs.stream().map(RunView::from).toList(), d.isMeet());
        }
    }

    public record MessageView(long id, MessageAuthorType authorType, AgentType agent, int roundNumber,
                              int cycle, String text, Instant createdAt) {
        static MessageView from(Message m) {
            return new MessageView(m.getId(), m.getAuthorType(), m.getAgent(), m.getRoundNumber(),
                    m.getCycle(), m.getText(), m.getCreatedAt());
        }
    }

    public record Results<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
        static <T> Results<T> of(Page<T> result) {
            return new Results<>(result.getContent(), result.getNumber(), result.getSize(),
                    result.getTotalElements(), result.getTotalPages());
        }
    }
}
