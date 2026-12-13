package lanser.agent.council.enums;

// The first five ordinals are already stored in local Hibernate databases.
public enum DiscussionStatus {
    OPEN, IN_PROGRESS, WAITING_FOR_DECISION, RESOLVED, CANCELLED, PAUSED, FAILED, REJECTED
}
