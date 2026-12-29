package dev.dwe.sdk.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.sdk.internal.DeterministicExecutor.Coroutine;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Workflow code runs on its own thread, but never at the same time as the thread driving it:
 * control is handed back and forth, so from the workflow's point of view there is one thread.
 */
class DeterministicExecutorTest {

    @Test
    void controlAlternatesStrictlyBetweenTheDriverAndTheBodyWithNoSharedLocks() {
        // A plain ArrayList, no synchronisation: only the handoff makes this safe and ordered.
        List<String> trace = new ArrayList<>();
        Coroutine co = DeterministicExecutor.spawn("w", () -> {
            for (int i = 0; i < 1000; i++) {
                trace.add("body " + i);
                DeterministicExecutor.yieldNow();
            }
        });

        for (int i = 0; i < 1000; i++) {
            trace.add("driver " + i);
            assertTrue(co.resume(), "the body yielded, so it is still alive");
        }
        assertFalse(co.resume(), "the last resume lets the body finish");

        for (int i = 0; i < 1000; i++) {
            assertEquals("driver " + i, trace.get(2 * i));
            assertEquals("body " + i, trace.get(2 * i + 1));
        }
    }

    @Test
    void theBodyRunsOnAnotherThreadAndNothingRunsUntilTheFirstResume() {
        AtomicReference<Thread> bodyThread = new AtomicReference<>();
        Coroutine co = DeterministicExecutor.spawn("w", () -> bodyThread.set(Thread.currentThread()));

        assertNull(bodyThread.get(), "spawn alone runs nothing");
        co.resume();

        assertNotNull(bodyThread.get());
        assertTrue(!Thread.currentThread().equals(bodyThread.get()));
        assertTrue(co.isDone());
    }

    @Test
    void anExceptionInTheBodyIsCapturedForTheDriverNotLost() {
        var boom = new IllegalStateException("boom");
        Coroutine co = DeterministicExecutor.spawn("w", () -> {
            throw boom;
        });

        assertFalse(co.resume());

        assertTrue(co.isDone());
        assertSame(boom, co.failure());
    }

    @Test
    void destroyUnwindsABlockedBodyThroughItsFinallyBlocksAndEndsTheThread() throws Exception {
        AtomicBoolean cleanedUp = new AtomicBoolean();
        AtomicReference<Thread> thread = new AtomicReference<>();
        Coroutine co = DeterministicExecutor.spawn("w", () -> {
            thread.set(Thread.currentThread());
            try {
                DeterministicExecutor.yieldNow();
                throw new AssertionError("a destroyed body must never continue past its yield");
            } finally {
                cleanedUp.set(true);
            }
        });
        assertTrue(co.resume());

        co.destroy();

        assertTrue(cleanedUp.get());
        assertTrue(co.isDone());
        thread.get().join(5000);
        assertFalse(thread.get().isAlive());
    }

    @Test
    void aBodyCannotSwallowADestroyByCatchingExceptionOrThrowable() throws Exception {
        AtomicBoolean continued = new AtomicBoolean();
        AtomicReference<Thread> thread = new AtomicReference<>();
        Coroutine co = DeterministicExecutor.spawn("w", () -> {
            thread.set(Thread.currentThread());
            try {
                DeterministicExecutor.yieldNow();
            } catch (Exception e) {
                continued.set(true);
            }
            // A catch (Throwable) here would be a bug in workflow code; the unwind must still end the thread.
        });
        co.resume();

        co.destroy();

        assertFalse(continued.get(), "catch (Exception) must not intercept a destroy");
        thread.get().join(5000);
        assertFalse(thread.get().isAlive());
    }

    @Test
    void destroyingACoroutineThatNeverStartedRunsNothing() {
        AtomicBoolean ran = new AtomicBoolean();
        Coroutine co = DeterministicExecutor.spawn("w", () -> ran.set(true));

        co.destroy();

        assertFalse(ran.get());
        assertTrue(co.isDone());
        assertFalse(co.resume());
    }

    @Test
    void currentIsTheRunningCoroutineInsideAndNullOutside() {
        AtomicReference<Coroutine> seen = new AtomicReference<>();
        Coroutine co = DeterministicExecutor.spawn("w", () -> seen.set(DeterministicExecutor.current()));

        assertNull(DeterministicExecutor.current());
        co.resume();

        assertSame(co, seen.get());
    }

    @Test
    void yieldingOutsideAWorkflowThreadIsAnError() {
        assertThrows(IllegalStateException.class, DeterministicExecutor::yieldNow);
    }

    /**
     * Workflow code that wraps a blocking call in catch (Throwable) inside a loop swallows the
     * destroy signal every time. destroy() must still return: a worker thread that waits on a
     * misbehaving workflow forever would stop answering every other workflow task.
     */
    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void destroyReturnsEvenWhenTheBodySwallowsThrowableInALoop() {
        AtomicInteger yields = new AtomicInteger();
        Coroutine co = DeterministicExecutor.spawn("swallower", () -> {
            while (true) {
                try {
                    yields.incrementAndGet();
                    DeterministicExecutor.yieldNow();
                } catch (Throwable swallowed) {
                    // workflow bug: the destroy signal is eaten and the loop goes round again
                }
            }
        });
        assertTrue(co.resume());

        co.destroy();

        assertTrue(yields.get() >= 1);
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void aBodyThatSwallowsTheDestroyDoesNotKeepAThreadSpinning() throws Exception {
        AtomicInteger yields = new AtomicInteger();
        Coroutine co = DeterministicExecutor.spawn("swallower", () -> {
            while (true) {
                try {
                    yields.incrementAndGet();
                    DeterministicExecutor.yieldNow();
                } catch (Throwable swallowed) {
                    // see above
                }
            }
        });
        co.resume();
        co.destroy();

        int atDestroy = yields.get();
        Thread.sleep(200);

        assertEquals(atDestroy, yields.get(), "an abandoned body must be parked, not spinning a core");
    }
}
