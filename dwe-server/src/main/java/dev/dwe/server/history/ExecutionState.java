package dev.dwe.server.history;

import java.time.Instant;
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
        int wtFailures,
        Instant lastEventTime) {

    /**
     * The time to record on an event written now (ADR-030): the writer's clock, but never before the run's last event. The
     * row this state was read from is the one the append is conditional on, so {@code lastEventTime} is still current when
     * the append commits.
     */
    public Instant eventTime(Instant wallClock) {
        return wallClock.isAfter(lastEventTime) ? wallClock : lastEventTime;
    }

    public static final int RUNNING = 0;
    public static final int COMPLETED = 1;
    public static final int FAILED = 2;

    public ExecutionState(
            int shardId, String workflowId, UUID runId, String workflowType, String taskQueue, int state, long nextEventId) {
        this(shardId, workflowId, runId, workflowType, taskQueue, state, nextEventId, 0, Instant.EPOCH);
    }

    public ExecutionState(
            int shardId, String workflowId, UUID runId, String workflowType, String taskQueue, int state, long nextEventId,
            int wtFailures) {
        this(shardId, workflowId, runId, workflowType, taskQueue, state, nextEventId, wtFailures, Instant.EPOCH);
    }
}
