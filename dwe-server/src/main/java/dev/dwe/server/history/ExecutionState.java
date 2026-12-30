package dev.dwe.server.history;

import java.util.UUID;

/**
 * The mutable row of one run. {@code state}: 0 RUNNING, 1 COMPLETED, 2 FAILED.
 * {@code wtFailures}: consecutive failures of the workflow task now pending (0 when it is healthy).
 */
public record ExecutionState(
        int shardId,
        String workflowId,
        UUID runId,
        String workflowType,
        String taskQueue,
        int state,
        long nextEventId,
        int wtFailures) {

    public static final int RUNNING = 0;
    public static final int COMPLETED = 1;
    public static final int FAILED = 2;

    public ExecutionState(
            int shardId, String workflowId, UUID runId, String workflowType, String taskQueue, int state, long nextEventId) {
        this(shardId, workflowId, runId, workflowType, taskQueue, state, nextEventId, 0);
    }
}
