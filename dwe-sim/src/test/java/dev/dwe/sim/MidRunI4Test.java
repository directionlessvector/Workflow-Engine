package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * At quiescence no run is RUNNING, so I4 on the final snapshot only fires when a run is stuck. A workflow that is
 * lost for a while and found again (or one that is lost in the middle and finishes anyway) is visible only to a check
 * that reads the database between steps.
 */
class MidRunI4Test {

    /** Hides one unstarted workflow task's outbox row for exactly one step, then puts it back. */
    private static java.util.function.IntConsumer hideOneRowForOneStep(JdbcTemplate jdbc, AtomicReference<Long> hidden, AtomicInteger hiddenAt) {
        return step -> {
            if (hidden.get() != null && step == hiddenAt.get() + 1) {
                jdbc.update("UPDATE transfer_tasks SET scheduled_event_id = scheduled_event_id - 1000000 WHERE task_id = ?", hidden.get());
                return;
            }
            if (hidden.get() == null && step >= 100 && step % 50 == 0) {
                var ids = jdbc.queryForList(
                        "SELECT t.task_id FROM transfer_tasks t JOIN workflow_executions e ON e.run_id = t.run_id AND e.state = 0"
                                + " WHERE t.kind = 0 ORDER BY t.task_id LIMIT 1", Long.class);
                if (!ids.isEmpty()) {
                    jdbc.update("UPDATE transfer_tasks SET scheduled_event_id = scheduled_event_id + 1000000 WHERE task_id = ?", ids.get(0));
                    hidden.set(ids.get(0));
                    hiddenAt.set(step);
                }
            }
        };
    }

    @Test
    void aWorkflowTaskLostForOneStepIsReportedEvenThoughTheRunEndsCleanly() {
        var cluster = FaultFreeRunTest.clusterFor(1);
        var jdbc = new JdbcTemplate(cluster.dataSource());
        var hidden = new AtomicReference<Long>();
        var hiddenAt = new AtomicInteger();
        var v = Driver.run(cluster, new Driver.Options(1, 100).betweenSteps(hideOneRowForOneStep(jdbc, hidden, hiddenAt)));

        assertThat(hidden.get()).as("the test found a row to hide").isNotNull();
        assertThat(v.quiescent()).isTrue();
        assertThat(v.violations()).extracting(x -> x.rule()).contains("I4");
        assertThat(v.violations().get(0).detail()).contains("step " + hiddenAt.get());
        // the tampering was undone: only I4 saw it, and the final state is a clean run
        assertThat(v.violations()).extracting(x -> x.rule()).containsOnly("I4");
    }

    @Test
    void aFaultFreeRunHasNoMidRunI4Findings() {
        for (long seed = 1; seed <= 3; seed++) {
            var v = Driver.run(FaultFreeRunTest.clusterFor(seed), new Driver.Options(seed, 100));
            assertThat(v.violations()).as("seed %d", seed).isEmpty();
        }
    }
}
