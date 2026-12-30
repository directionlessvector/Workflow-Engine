package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.event.Event;
import dev.dwe.server.history.TransferTask;
import dev.dwe.sim.check.Snapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * One test per fault. Each first proves the fault fired (the trace or the engine's own queue shows it), then that the
 * invariants hold.
 */
class FaultInjectionTest {

    private static final PollTaskRequest POLL = new PollTaskRequest(SimWorkflow.TASK_QUEUE, "w");

    private static Driver.Verdict run(long seed, int workflows, int servers, int shards, String... kinds) {
        var cluster = Clusters.get(servers, shards);
        return Driver.run(cluster, new Driver.Options(seed, workflows).withFaults(kinds).withTrace());
    }

    // ------------------------------------------------------------------ 1. duplicated task

    @Test
    void aDuplicatedTaskIsStartedOnce() throws Exception {
        // the engine alone: the first delivery is taken, then the same outbox row is delivered again
        SimCluster c = Clusters.get(1, 1);
        c.reset(1);
        var server = c.server(0);
        var run = server.workflows().start(new StartWorkflowRequest("dup", SimWorkflow.TYPE, SimWorkflow.TASK_QUEUE, null, null, null));
        TransferTask row = server.history().loadTransferTasks(0).get(0);
        assertThat(server.workflows().pollWorkflowTask(POLL)).isPresent(); // first delivery: started
        server.matching().push(row); // the duplicate
        assertThat(server.matching().pending(TransferTask.WORKFLOW, SimWorkflow.TASK_QUEUE)).as("the duplicate is queued: the fault fired").isEqualTo(1);
        assertThat(server.workflows().pollWorkflowTask(POLL)).as("a second delivery of a started task starts nothing").isEmpty();
        List<Event> history = Snapshot.load(c.dataSource()).eventsOf(run.runId());
        assertThat(history).filteredOn(e -> e instanceof Event.WorkflowTaskStarted).hasSize(1);
        assertThat(server.matching().pending(TransferTask.WORKFLOW, SimWorkflow.TASK_QUEUE)).isZero();
    }

    @Test
    void theSeedInjectsDuplicatedTasksAndEveryInvariantHolds() {
        int fired = 0;
        for (long seed = 1; seed <= 3; seed++) {
            var v = run(seed, 60, 2, 3, Faults.DUP_TASK);
            assertThat(v.violations()).as("seed %d", seed).isEmpty();
            assertThat(v.quiescent()).as("seed %d", seed).isTrue();
            fired += v.ops().getOrDefault("FAULT_DUP_TASK", 0);
            assertThat(v.trace()).anyMatch(l -> l.contains("FAULT_DUP_TASK"));
        }
        assertThat(fired).as("duplicate deliveries injected").isGreaterThan(0);
    }

    @Test
    void theSameSeedInjectsTheSameFaultsAndGivesTheSameFingerprintAndTrace() {
        var a = run(2, 60, 2, 3, Faults.DUP_TASK);
        var b = run(2, 60, 2, 3, Faults.DUP_TASK);
        assertThat(b.traceHash()).isEqualTo(a.traceHash());
        assertThat(b.fingerprint()).isEqualTo(a.fingerprint());
    }
}
