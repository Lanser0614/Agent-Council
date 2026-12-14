package lanser.agent.council.enums;

// Persisted ordinals. Append only and extend discussions_status_check in a new migration.
public enum DiscussionStatus {
    OPEN, IN_PROGRESS, WAITING_FOR_DECISION, RESOLVED, CANCELLED, PAUSED, FAILED, REJECTED, ENDED
}
