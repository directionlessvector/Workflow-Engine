package dev.dwe.sdk.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.common.command.Command;
import dev.dwe.sdk.ActivityOptions;
import dev.dwe.sdk.Workflow;
import dev.dwe.sdk.internal.DeterministicExecutor.Coroutine;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** What workflow code may and may not do while its coroutine is being torn down (invariants 1 and 5). */
@Timeout(value = 10, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class DestroyedCoroutineTest {

    public interface Steps {
        String first(String in);

        String second(String in);
    }

    private static WorkflowContext freshContext() {
        return WorkflowContext.fromHistory(
                new H().started("run", "orders", H.json("x")).workflowTaskScheduled().workflowTaskStarted().build());
    }

    @Test
    void aFinallyBlockCannotEmitACommandWhileTheCoroutineIsBeingDestroyed() {
        WorkflowContext ctx = freshContext();
        Coroutine co = DeterministicExecutor.spawn("w", () -> WorkflowContext.runWith(ctx, () -> {
            Steps steps = Workflow.newActivityStub(Steps.class, ActivityOptions.defaults());
            try {
                steps.first("a");
            } finally {
                steps.second("b"); // runs during the unwind: must not become a command
            }
        }));
        assertTrue(co.resume());
        assertEquals(1, ctx.commands().size(), "only the first call was a real decision");

        co.destroy();

        assertEquals(1, ctx.commands().size(), "a call made during destroy must not add a command");
        assertEquals("first", ((Command.ScheduleActivityTask) ctx.commands().get(0)).activityType());
    }

    @Test
    void aCatchBlockCannotEmitACommandWhileTheCoroutineIsBeingDestroyed() {
        WorkflowContext ctx = freshContext();
        Coroutine co = DeterministicExecutor.spawn("w", () -> WorkflowContext.runWith(ctx, () -> {
            Steps steps = Workflow.newActivityStub(Steps.class, ActivityOptions.defaults());
            try {
                steps.first("a");
            } catch (Throwable swallowed) {
                steps.second("b");
            }
        }));
        co.resume();

        co.destroy();

        assertEquals(1, ctx.commands().size());
    }

    @Test
    void aBodyThatSwallowsTheDestroyIsReportedAsAbandoned() {
        Coroutine co = DeterministicExecutor.spawn("swallower", () -> {
            while (true) {
                try {
                    DeterministicExecutor.yieldNow();
                } catch (Throwable swallowed) {
                    // keeps going
                }
            }
        });
        co.resume();

        co.destroy();

        assertTrue(co.isAbandoned());
    }

    @Test
    void aBodyThatUnwindsNormallyIsNotAbandoned() {
        Coroutine co = DeterministicExecutor.spawn("w", DeterministicExecutor::yieldNow);
        co.resume();

        co.destroy();

        assertFalse(co.isAbandoned());
        assertTrue(co.isDone());
    }

    @Test
    void aFinallyBlockThatBlocksAFewTimesStillUnwindsWithoutBeingAbandoned() {
        AtomicInteger blocked = new AtomicInteger();
        Coroutine co = DeterministicExecutor.spawn("w", () -> {
            try {
                DeterministicExecutor.yieldNow();
            } finally {
                for (int i = 0; i < 3; i++) {
                    blocked.incrementAndGet();
                    try {
                        DeterministicExecutor.yieldNow(); // cleanup that tries to wait: ends the unwind, no hang
                    } catch (DestroyedError e) {
                        // a careful cleanup path
                    }
                }
            }
        });
        co.resume();

        co.destroy();

        assertEquals(3, blocked.get());
        assertFalse(co.isAbandoned());
    }

    @Test
    void replayCountsAnAbandonedWorkflowThread() {
        // Uses the real replayer: a workflow that eats the destroy leaves a parked thread behind.
        int before = WorkflowReplayer.abandonedThreads();
        var def = WorkflowDefinition.of(WorkflowReplayerTest.Stubborn.class, WorkflowReplayerTest.StubbornImpl::new);
        var history = new H().started("run", "orders", H.json(new WorkflowReplayerTest.Order("o", 1)))
                .workflowTaskScheduled().workflowTaskStarted().build();

        WorkflowReplayer.replay(def, history);

        assertEquals(before + 1, WorkflowReplayer.abandonedThreads());
    }
}
