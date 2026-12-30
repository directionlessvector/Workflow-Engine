package dev.dwe.server.history;

import java.time.Instant;
import java.util.UUID;

/** One {@code timer_tasks} row. See docs/02-data-model.md for what {@code startedEventId} means per kind. */
public record TimerTask(
        int shardId, long taskId, Instant fireAt, String workflowId, UUID runId, int kind, long startedEventId, int attempt) {

    public static final int USER_TIMER = 0;
    public static final int ACTIVITY_SCHEDULE_TO_START = 1;
    public static final int ACTIVITY_START_TO_CLOSE = 2;
    public static final int ACTIVITY_RETRY = 3;
    public static final int WORKFLOW_TASK_TIMEOUT = 4;
    public static final int WORKFLOW_TASK_RETRY = 7;
}
