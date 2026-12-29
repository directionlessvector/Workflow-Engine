package dev.dwe.sdk;

import dev.dwe.sdk.internal.ActivityStubFactory;
import dev.dwe.sdk.internal.WorkflowContext;
import java.time.Duration;
import java.time.Instant;
import java.util.Random;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The workflow-visible API. Anything here that could return a different value on replay needs a
 * marker event (CLAUDE.md, invariant 1). Time and randomness come from the history; anything else
 * non-deterministic goes through {@link #sideEffect}.
 */
public final class Workflow {

    private Workflow() {}

    /**
     * A proxy whose calls become activity tasks. Inside a workflow, a call returns the recorded
     * result, or records the intent to run the activity and blocks. Activity types are method
     * names, so overloaded activity methods are not allowed.
     */
    public static <T> T newActivityStub(Class<T> activityInterface, ActivityOptions options) {
        return ActivityStubFactory.create(activityInterface, options);
    }

    /** The time recorded on the WorkflowTaskStarted event of the task now running (invariant 7). */
    public static Instant now() {
        return WorkflowContext.current().now();
    }

    /** Blocks the workflow for {@code duration} of server time; survives restarts of everything. */
    public static void sleep(Duration duration) {
        WorkflowContext.current().sleep(duration);
    }

    /** Derived from the run id and a call counter, so every replay of a run sees the same values. */
    public static UUID randomUUID() {
        return WorkflowContext.current().randomUuid();
    }

    /** Seeded from the run id and a call counter, so every replay of a run sees the same sequence. */
    public static Random newRandom() {
        return WorkflowContext.current().newRandom();
    }

    /**
     * Runs {@code supplier} the first time only and records its value in history; replays return
     * the recorded value without calling it.
     */
    public static <T> T sideEffect(Class<T> type, Supplier<T> supplier) {
        return WorkflowContext.current().sideEffect(type, supplier);
    }
}
