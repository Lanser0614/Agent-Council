package lanser.agent.council.discussion;

import lanser.agent.council.agent.AgentType;
import lanser.agent.council.instructions.AgentSettings;
import org.springframework.beans.factory.annotation.Value;
import lanser.agent.council.entity.*;
import lanser.agent.council.project.ProjectPaths;
import lanser.agent.council.repo.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import lanser.agent.council.realtime.DiscussionEvent;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;

import static lanser.agent.council.discussion.CouncilApi.*;

@Service
@Transactional(readOnly = true)
public class CouncilService {
    private final ProjectRepository projects;
    private final DiscussionRepository discussions;
    private final ApplicationEventPublisher events;
    private final MessageRepository messages;
    private final UserRepository users;
    private final ProjectPaths paths;
    private final AgentRunRepository runs;
    private final boolean detectStack;

    public CouncilService(ProjectRepository projects, DiscussionRepository discussions, ApplicationEventPublisher events,
                          MessageRepository messages, UserRepository users, ProjectPaths paths, AgentRunRepository runs,
                          @Value("${council.agent-config.auto-detect}") boolean detectStack) {
        this.detectStack = detectStack;
        this.runs = runs;
        this.projects = projects;
        this.discussions = discussions;
        this.events = events;
        this.messages = messages;
        this.users = users;
        this.paths = paths;
    }

    private PageRequest page(int index, int size) {
        if (index < 0 || size < 1 || size > 100 || (long) index * size > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Допустимые значения page ≥ 0 и size от 1 до 100");
        }
        return PageRequest.of(index, size);
    }

    @Transactional
    public ProjectView create(long owner, NewProject request) {
        var path = paths.resolve(request.projectPath());
        return ProjectView.from(projects.save(new Project(owner, request.name().strip(), path.toString(),
                AgentSettings.defaults(detectStack))));
    }

    public Results<ProjectView> projects(long owner, int page, int size) {
        return Results.of(projects.findByOwnerIdOrderByIdDesc(owner, page(page, size)).map(ProjectView::from));
    }

    @Transactional
    public DiscussionView create(long owner, NewDiscussion request) {
        var project = projects.findByIdAndOwnerId(request.projectId(), owner).orElseThrow();
        var agents = request.agents() == null ? EnumSet.allOf(AgentType.class) : request.agents();
        var discussion = discussions.save(new Discussion(request.title().strip(), project,
                agents, request.maxRounds() == null ? 3 : request.maxRounds(), Boolean.TRUE.equals(request.meet())));
        if (request.firstMessage() != null) {
            if (request.firstMessage().isBlank()) throw new IllegalArgumentException("Вопрос пуст");
            messages.save(Message.question(discussion, users.getReferenceById(owner), request.firstMessage()));
        }
        discussions.flush();
        events.publishEvent(DiscussionEvent.of(owner, discussion, "discussion.created"));
        return DiscussionView.from(discussion);
    }

    public Results<DiscussionView> discussions(long owner, Long project, int page, int size) {
        var paging = page(page, size);
        var result = project == null ? discussions.findByProjectOwnerIdOrderByIdDesc(owner, paging)
                : discussions.findByProjectIdAndProjectOwnerIdOrderByIdDesc(project, owner, paging);
        return Results.of(result.map(DiscussionView::from));
    }

    public DiscussionView get(long owner, long id) {
        var d = discussions.findByIdAndProjectOwnerId(id, owner).orElseThrow();
        return DiscussionView.from(d, runs.findByDiscussionIdAndCycle(id, d.getCycle()));
    }

    @Transactional
    public DiscussionView participants(long owner, long id, Participants request) {
        var discussion = discussions.findLockedByIdAndProjectOwnerId(id, owner).orElseThrow();
        discussion.changeParticipants(request.agents());
        discussions.flush();
        events.publishEvent(DiscussionEvent.of(owner, discussion, "participants.updated"));
        return DiscussionView.from(discussion);
    }

    @Transactional
    public MessageView send(long owner, long id, Question question) {
        var discussion = discussions.findLockedByIdAndProjectOwnerId(id, owner).orElseThrow();
        var message = messages.saveAndFlush(Message.question(discussion, users.getReferenceById(owner), question.text()));
        events.publishEvent(DiscussionEvent.of(owner, discussion, "message.created"));
        return MessageView.from(message);
    }

    public Results<MessageView> messages(long owner, long id, int page, int size) {
        discussions.findByIdAndProjectOwnerId(id, owner).orElseThrow();
        return Results.of(messages.findByDiscussionIdOrderByIdAsc(id, page(page, size)).map(MessageView::from));
    }
}
