package dev.dwe.sdk.worker;

import java.time.Duration;

/**
 * {@code maxWorkflowTasks}: the workflow poller stops after taking this many tasks (0 = never
 * stops). It lets a caller hold a worker between two workflow tasks, which the worker-kill test
 * relies on while there are no workflow-task timeouts (Phase 2). The activity poller is unaffected.
 */
public record WorkerOptions(int maxWorkflowTasks, Duration errorBackoff) {

    public static WorkerOptions defaults() {
        return new WorkerOptions(0, Duration.ofSeconds(1));
    }

    public WorkerOptions withMaxWorkflowTasks(int max) {
        return new WorkerOptions(max, errorBackoff);
    }
}
