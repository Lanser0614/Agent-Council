package lanser.agent.council.realtime;

import lanser.agent.council.entity.Discussion;
import lanser.agent.council.enums.DiscussionStatus;

public record DiscussionEvent(long owner, long discussionId, String type, DiscussionStatus status,
                              int roundNumber, long version) {
    public static DiscussionEvent of(long owner, Discussion discussion, String type) {
        return new DiscussionEvent(owner, discussion.getId(), type, discussion.getStatus(),
                discussion.getRoundNumber(), discussion.getVersion());
    }
}
