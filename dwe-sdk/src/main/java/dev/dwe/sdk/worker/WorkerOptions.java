package dev.dwe.sdk.worker;

import java.time.Duration;

/**
 * {@code maxWorkflowTasks}: the workflow poller stops after taking this many tasks (0 = never
 * stops). It lets a caller hold a worker between two workflow tasks, which the worker-kill test
 * relies on while there are no workflow-task timeouts (Phase 2). The activity poller is unaffected. The limit
 * counts across every owner the worker polls. {@code topologyRefresh}: how often the worker re-reads which servers own
 * which shards; a failed poll triggers a re-read at once.
 */
public record WorkerOptions(int maxWorkflowTasks, Duration errorBackoff, Duration topologyRefresh) {

    public WorkerOptions(int maxWorkflowTasks, Duration errorBackoff) {
        this(maxWorkflowTasks, errorBackoff, Duration.ofSeconds(5));
    }

    public static WorkerOptions defaults() {
        return new WorkerOptions(0, Duration.ofSeconds(1));
    }

    public WorkerOptions withMaxWorkflowTasks(int max) {
        return new WorkerOptions(max, errorBackoff, topologyRefresh);
    }
}
