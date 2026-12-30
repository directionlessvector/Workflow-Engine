package dev.dwe.server.history;

/**
 * Where the run's latest workflow task stands, read from the history. Ids are -1 when absent.
 * A run has at most one pending task (ADR-021): the latest scheduled one that has not completed.
 */
public record WorkflowTaskStatus(long scheduledEventId, long startedEventId, boolean completed) {

    public boolean pending() {
        return scheduledEventId >= 0 && !completed;
    }

    public boolean started() {
        return startedEventId >= 0;
    }
}
