package dev.dwe.sdk.internal;

import java.util.concurrent.Semaphore;

/**
 * Runs workflow code as a coroutine: its own thread, but strictly one of (driver, coroutine) at a
 * time. Control moves only at {@link Coroutine#resume} and {@link #yieldNow}, each a semaphore
 * handoff, which also gives the happens-before edges that make unsynchronised state safe. From
 * the workflow's point of view there is exactly one thread and it only stops where it blocks.
 */
public final class DeterministicExecutor {

    private static final ThreadLocal<Coroutine> CURRENT = new ThreadLocal<>();

    private DeterministicExecutor() {}

    /** Creates a coroutine. Nothing runs until the first {@link Coroutine#resume}. */
    public static Coroutine spawn(String name, Runnable body) {
        return new Coroutine(name, body);
    }

    /** The coroutine running on this thread, or null when called from anywhere else. */
    public static Coroutine current() {
        return CURRENT.get();
    }

    /** Called from workflow code to block: hands control back to the driver until resumed. */
    public static void yieldNow() {
        Coroutine co = CURRENT.get();
        if (co == null) {
            throw new IllegalStateException("blocking workflow call made outside a workflow thread");
        }
        co.yieldFromBody();
    }

    public static final class Coroutine {

        private final Semaphore toBody = new Semaphore(0);
        private final Semaphore toDriver = new Semaphore(0);
        private final Thread thread;
        private volatile boolean started;
        private volatile boolean done;
        private volatile boolean destroyed;
        private volatile Throwable failure;

        private Coroutine(String name, Runnable body) {
            this.thread = Thread.ofPlatform().daemon().name("dwe-workflow-" + name).unstarted(() -> {
                toBody.acquireUninterruptibly();
                CURRENT.set(this);
                try {
                    if (!destroyed) {
                        body.run();
                    }
                } catch (DestroyedError expected) {
                    // the driver ended this coroutine: the unwind is the point
                } catch (Throwable t) {
                    failure = t;
                } finally {
                    CURRENT.remove();
                    done = true;
                    toDriver.release();
                }
            });
        }

        /** Runs the body until it blocks or ends. True if it is still alive (blocked). */
        public boolean resume() {
            if (done) {
                return false;
            }
            if (!started) {
                started = true;
                thread.start();
            }
            toBody.release();
            toDriver.acquireUninterruptibly();
            return !done;
        }

        public boolean isDone() {
            return done;
        }

        /** What the body threw, or null. */
        public Throwable failure() {
            return failure;
        }

        /** Ends a blocked body by unwinding it, running its finally blocks, and waits for it. */
        public void destroy() {
            if (done) {
                return;
            }
            destroyed = true;
            if (!started) {
                done = true;
                return;
            }
            toBody.release();
            toDriver.acquireUninterruptibly();
        }

        private void yieldFromBody() {
            if (destroyed) {
                throw new DestroyedError(); // a finally block that blocks again must not hang the unwind
            }
            toDriver.release();
            toBody.acquireUninterruptibly();
            if (destroyed) {
                throw new DestroyedError();
            }
        }
    }
}
