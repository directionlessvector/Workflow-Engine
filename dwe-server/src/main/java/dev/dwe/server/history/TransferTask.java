package dev.dwe.server.history;

import java.util.UUID;

/** One {@code transfer_tasks} row. {@code kind}: 0 workflow task, 1 activity task, 2 close. */
public record TransferTask(
        int shardId, long taskId, int kind, String workflowId, UUID runId, long scheduledEventId, String taskQueue) {

    public static final int WORKFLOW = 0;
    public static final int ACTIVITY = 1;
}
