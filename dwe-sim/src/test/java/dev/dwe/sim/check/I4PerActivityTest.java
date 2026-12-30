package dev.dwe.sim.check;

import static dev.dwe.sim.check.InvariantCheckersTest.actScheduled;
import static dev.dwe.sim.check.InvariantCheckersTest.started;
import static dev.dwe.sim.check.InvariantCheckersTest.timer;
import static dev.dwe.sim.check.InvariantCheckersTest.transfer;
import static dev.dwe.sim.check.InvariantCheckersTest.withRows;
import static dev.dwe.sim.check.InvariantCheckersTest.wtCompleted;
import static dev.dwe.sim.check.InvariantCheckersTest.wtScheduled;
import static dev.dwe.sim.check.InvariantCheckersTest.wtStarted;
import static org.assertj.core.api.Assertions.assertThat;

import dev.dwe.common.event.Event;
import java.util.List;
import org.junit.jupiter.api.Test;

/** An activity timer covers only the activity it names (timer_tasks.started_event_id), not every open activity of the run. */
class I4PerActivityTest {

    private static final List<Event> TWO_OPEN = List.of(started(1, 0), wtScheduled(2, 0), wtStarted(3, 0, 2), wtCompleted(4, 0, 2),
            actScheduled(5, 0), actScheduled(6, 0));

    @Test
    void aTimerForOnlyOneOfTwoOpenActivitiesLeavesTheOtherLost() {
        for (int kind : new int[] {1, 2, 3}) {
            var v = Invariants.noLostWorkflow(withRows(TWO_OPEN, List.of(), List.of(timer(kind, 5))));
            assertThat(v).as("kind %d", kind).hasSize(1);
            assertThat(v.get(0).detail()).contains("activity 6");
        }
    }

    @Test
    void aTransferRowForOneAndATimerForTheOtherCoversBoth() {
        assertThat(Invariants.noLostWorkflow(withRows(TWO_OPEN, List.of(transfer(1, 6)), List.of(timer(1, 5))))).isEmpty();
    }

    @Test
    void aTimerForEachActivityCoversBoth() {
        assertThat(Invariants.noLostWorkflow(withRows(TWO_OPEN, List.of(), List.of(timer(2, 5), timer(3, 6))))).isEmpty();
    }
}
