package dev.dwe.server.history;

import java.util.List;
import java.util.UUID;

/**
 * A fenced write that appends no history: retry bookkeeping, timer handling, a failing workflow
 * task. Fenced on {@code range_id}; conditional on the execution row when
 * {@code expectedNextEventId} is set, and always on the rows named in {@code extras} (ADR-018).
 */
public record StateChange(
        String workflowId,
        UUID runId,
        Long expectedNextEventId,
        List<NewTransferTask> newTasks,
        List<Long> consumedTaskIds,
        StateExtras extras) {}
