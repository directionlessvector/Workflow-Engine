package dev.dwe.server.history;

import java.util.UUID;

/** Step (b) failed: {@code next_event_id} moved (or the run is gone). Reload and replay. */
public class HistoryConflictException extends RuntimeException {

    public HistoryConflictException(String workflowId, UUID runId, long expectedNextEventId) {
        super("history of " + workflowId + "/" + runId + " is not at next_event_id " + expectedNextEventId);
    }
}
