package dev.dwe.sdk.internal;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.sdk.ActivityOptions;
import dev.dwe.sdk.Workflow;
import dev.dwe.sdk.WorkflowMethod;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Invariant 5: commands the code produces must match the commands history already records for the
 * same task. A mismatch is a NonDeterminismException, so no commands are returned and nothing is
 * ever appended.
 */
class NonDeterminismTest {

    public interface Steps {
        String first(String in);

        String second(String in);
    }

    public interface Flipping {
        @WorkflowMethod
        String run(String in);
    }

    /** The static switch is the test's stand-in for "the code changed between two deployments". */
    static volatile String variant = "same";

    public static class FlippingImpl implements Flipping {
        @Override
        public String run(String in) {
            Steps steps = Workflow.newActivityStub(Steps.class, ActivityOptions.defaults());
            return switch (variant) {
                case "other-activity" -> steps.second(in);
                case "other-input" -> steps.first(in + "!");
                case "sleep-instead" -> {
                    Workflow.sleep(Duration.ofSeconds(1));
                    yield "x";
                }
                case "finish-early" -> "done";
                default -> {
                    String r = steps.first(in);
                    yield steps.second(r);
                }
            };
        }
    }

    private final WorkflowDefinition def = WorkflowDefinition.of(Flipping.class, FlippingImpl::new);

    @AfterEach
    void reset() {
        variant = "same";
    }

    /** Task 1 scheduled "first"; task 2 now starts after it completed. */
    private List<dev.dwe.common.event.Event> history() {
        H h = new H().started("run", "q", H.json("x")).workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted();
        long first = h.activityScheduled("first", H.json("x"));
        h.activityStarted(first).activityCompleted(first, H.json("r")).workflowTaskScheduled().workflowTaskStarted();
        return h.build();
    }

    @Test
    void codeThatProducesTheRecordedCommandsReplaysNormally() {
        assertDoesNotThrow(() -> WorkflowReplayer.replay(def, history()));
    }

    @Test
    void aDifferentActivityTypeThanTheOneRecordedIsNonDeterminism() {
        variant = "other-activity";

        var e = assertThrows(NonDeterminismException.class, () -> WorkflowReplayer.replay(def, history()));

        assertTrue(e.getMessage().contains("first") && e.getMessage().contains("second"), e.getMessage());
    }

    @Test
    void aDifferentActivityInputThanTheOneRecordedIsNonDeterminism() {
        variant = "other-input";

        assertThrows(NonDeterminismException.class, () -> WorkflowReplayer.replay(def, history()));
    }

    @Test
    void aTimerWhereHistoryRecordsAnActivityIsNonDeterminism() {
        variant = "sleep-instead";

        assertThrows(NonDeterminismException.class, () -> WorkflowReplayer.replay(def, history()));
    }

    @Test
    void aWorkflowThatNowFinishesWhereHistoryRecordsAnActivityIsNonDeterminism() {
        variant = "finish-early";

        assertThrows(NonDeterminismException.class, () -> WorkflowReplayer.replay(def, history()));
    }

    @Test
    void aWorkflowThatNowProducesFewerCommandsThanHistoryRecordsIsNonDeterminism() {
        // History recorded two commands in task 1; the code now produces only the first before blocking.
        H h = new H().started("run", "q", H.json("x")).workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted();
        h.activityScheduled("first", H.json("x"));
        h.activityScheduled("second", H.json("x"));
        h.workflowTaskScheduled().workflowTaskStarted();

        assertThrows(NonDeterminismException.class, () -> WorkflowReplayer.replay(def, h.build()));
    }
}
