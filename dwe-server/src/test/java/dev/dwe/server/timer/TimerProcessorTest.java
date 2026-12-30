package dev.dwe.server.timer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.server.history.TimerTask;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** The processor is a min-heap with a dispatcher. A timer fires late or on time, never early. */
class TimerProcessorTest {

    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

    /** A clock the test moves by hand. */
    static final class ManualClock extends Clock {
        volatile Instant now = T0;

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static TimerTask timer(long id, Instant fireAt) {
        return new TimerTask(0, id, fireAt, "wf", UUID.randomUUID(), TimerTask.USER_TIMER, 3, 1);
    }

    private final ManualClock clock = new ManualClock();
    private final List<Long> fired = new CopyOnWriteArrayList<>();
    private final TimerProcessor processor = new TimerProcessor(clock, Duration.ofSeconds(1));

    {
        processor.setHandler(t -> fired.add(t.taskId()));
    }

    @Test
    void nothingFiresBeforeItsTimeAndEverythingDueFiresOnce() {
        processor.schedule(timer(1, T0.plusSeconds(5)));

        assertEquals(0, processor.runDue());
        clock.advance(Duration.ofMillis(4999));
        assertEquals(0, processor.runDue(), "one millisecond early is still early");
        clock.advance(Duration.ofMillis(1));
        assertEquals(1, processor.runDue());
        assertEquals(0, processor.runDue(), "a fired timer does not fire again");
        assertEquals(List.of(1L), fired);
    }

    @Test
    void dueTimersFireInFireTimeOrderWhateverTheOrderTheyWereScheduledIn() {
        processor.schedule(timer(3, T0.plusSeconds(30)));
        processor.schedule(timer(1, T0.plusSeconds(10)));
        processor.schedule(timer(2, T0.plusSeconds(20)));
        clock.advance(Duration.ofSeconds(60));

        processor.runDue();

        assertEquals(List.of(1L, 2L, 3L), fired);
    }

    @Test
    void resetReplacesWhatIsScheduledSoARestartReloadsFromTheTable() {
        processor.schedule(timer(1, T0.plusSeconds(1)));
        Collection<TimerTask> reloaded = List.of(timer(7, T0.plusSeconds(2)), timer(8, T0.plusSeconds(3)));

        processor.reset(reloaded);
        clock.advance(Duration.ofSeconds(10));
        processor.runDue();

        assertEquals(List.of(7L, 8L), fired, "the timer that was only in memory is gone; the table's timers fire");
    }

    @Test
    void aTimerWhoseHandlerFailsIsNotLostAndIsRetriedAfterTheRetryDelay() {
        List<Long> attempts = new ArrayList<>();
        var flaky = new TimerProcessor(clock, Duration.ofSeconds(1));
        flaky.setHandler(t -> {
            attempts.add(t.taskId());
            if (attempts.size() == 1) {
                throw new IllegalStateException("database down");
            }
        });
        flaky.schedule(timer(1, T0));

        flaky.runDue();
        assertEquals(1, attempts.size());
        flaky.runDue();
        assertEquals(1, attempts.size(), "it must not be retried before the retry delay");
        clock.advance(Duration.ofSeconds(1));
        flaky.runDue();

        assertEquals(2, attempts.size());
        clock.advance(Duration.ofHours(1));
        assertEquals(0, flaky.runDue(), "and once handled it is done");
    }

    @Test
    void theNextFireTimeIsTheEarliestScheduled() {
        assertTrue(processor.nextFireAt().isEmpty());
        processor.schedule(timer(1, T0.plusSeconds(9)));
        processor.schedule(timer(2, T0.plusSeconds(4)));

        assertEquals(T0.plusSeconds(4), processor.nextFireAt().orElseThrow());
    }

    @Test
    @Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void theDispatcherThreadFiresATimerOnTheRealClockAndNeverEarly() throws Exception {
        var real = new TimerProcessor(Clock.systemUTC(), Duration.ofSeconds(1));
        CountDownLatch done = new CountDownLatch(1);
        List<Instant> firedAt = new CopyOnWriteArrayList<>();
        real.setHandler(t -> {
            firedAt.add(Instant.now());
            done.countDown();
        });
        real.start();
        try {
            Instant fireAt = Instant.now().plusMillis(300);
            real.schedule(timer(1, fireAt));

            assertTrue(done.await(10, TimeUnit.SECONDS), "the dispatcher must wake for a timer scheduled while it waits");
            assertTrue(!firedAt.get(0).isBefore(fireAt), "fired at " + firedAt.get(0) + " before " + fireAt);
        } finally {
            real.stop();
        }
    }

    @Test
    void anErrorFromAHandlerDoesNotKillTheDispatcherAndTheTimerIsRetried() throws Exception {
        var attempts = new java.util.concurrent.atomic.AtomicInteger();
        var done = new CountDownLatch(1);
        var real = new TimerProcessor(java.time.Clock.systemUTC(), Duration.ofMillis(50));
        real.setHandler(t -> {
            if (attempts.incrementAndGet() == 1) {
                throw new AssertionError("an Error, not an Exception");
            }
            done.countDown();
        });
        real.start();
        try {
            real.schedule(timer(1, Instant.now()));
            assertTrue(done.await(5, TimeUnit.SECONDS), "the dispatcher survived the Error and retried the timer");
            real.schedule(timer(2, Instant.now()));
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (attempts.get() < 3 && System.nanoTime() < until) {
                Thread.sleep(10);
            }
        } finally {
            real.stop();
        }
        assertEquals(3, attempts.get(), "and it still fires timers scheduled after the Error");
    }
}
