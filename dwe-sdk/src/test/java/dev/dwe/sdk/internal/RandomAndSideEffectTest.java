package dev.dwe.sdk.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import dev.dwe.common.command.Command;
import dev.dwe.sdk.Workflow;
import dev.dwe.sdk.WorkflowMethod;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Anything that could differ between replays is either derived from the history or recorded in it. */
class RandomAndSideEffectTest {

    public interface Rolling {
        @WorkflowMethod
        String run(String in);
    }

    public static class RollingImpl implements Rolling {
        @Override
        public String run(String in) {
            var rnd = Workflow.newRandom();
            return Workflow.randomUUID() + "," + Workflow.randomUUID() + "," + rnd.nextLong() + "," + rnd.nextLong();
        }
    }

    public interface Effecting {
        @WorkflowMethod
        Integer run(String in);
    }

    static final AtomicInteger CALLS = new AtomicInteger();

    public static class EffectingImpl implements Effecting {
        @Override
        public Integer run(String in) {
            int value = Workflow.sideEffect(Integer.class, () -> 100 + CALLS.incrementAndGet());
            Workflow.sleep(Duration.ofSeconds(1)); // blocks, so the marker is recorded in a task of its own
            return value;
        }
    }

    private static final UUID RUN_A = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID RUN_B = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");

    private static List<dev.dwe.common.event.Event> firstTask() {
        return new H().started("run", "q", H.json("x")).workflowTaskScheduled().workflowTaskStarted().build();
    }

    private String result(UUID runId) {
        var def = WorkflowDefinition.of(Rolling.class, RollingImpl::new);
        var done = (Command.CompleteWorkflowExecution) WorkflowReplayer.replay(def, runId, firstTask()).get(0);
        return done.result().asText();
    }

    @Test
    void randomValuesAreIdenticalOnEveryReplayOfTheSameRun() {
        assertEquals(result(RUN_A), result(RUN_A));
    }

    @Test
    void randomValuesDifferBetweenRuns() {
        assertNotEquals(result(RUN_A), result(RUN_B));
    }

    @Test
    void successiveRandomUuidsWithinOneRunDiffer() {
        String[] parts = result(RUN_A).split(",");
        assertNotEquals(parts[0], parts[1]);
    }

    @Test
    void aFirstSideEffectRunsTheSupplierAndRecordsItsValueAsAMarkerCommand() {
        CALLS.set(0);
        var def = WorkflowDefinition.of(Effecting.class, EffectingImpl::new);

        var commands = WorkflowReplayer.replay(def, RUN_A, firstTask());

        assertEquals(1, CALLS.get());
        assertEquals(List.of(
                new Command.RecordMarker("SideEffect", H.json(101)),
                new Command.StartTimer("t1", Duration.ofSeconds(1))), commands);
    }

    @Test
    void aRecordedSideEffectIsReplayedFromTheMarkerAndTheSupplierIsNeverCalledAgain() {
        CALLS.set(0);
        var def = WorkflowDefinition.of(Effecting.class, EffectingImpl::new);
        var history = new H().started("run", "q", H.json("x")).workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted()
                .marker("SideEffect", H.json(555)).timerStarted("t1", Duration.ofSeconds(1)).timerFired("t1")
                .workflowTaskScheduled().workflowTaskStarted().build();

        var commands = WorkflowReplayer.replay(def, RUN_A, history);

        assertEquals(0, CALLS.get(), "replay must not re-run the side effect");
        assertEquals(List.of(new Command.CompleteWorkflowExecution(H.json(555))), commands);
    }
}
