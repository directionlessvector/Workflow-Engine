package dev.dwe.server.timer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.server.history.TimerTask;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

/** ADR-031: the heap never holds one timer twice, and forgets a timer when it is done with it. */
class TimerProcessorDedupeTest {

    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

    private static TimerTask timer(int shard, long id) {
        return new TimerTask(shard, id, T0.plusSeconds(1), "wf", UUID.randomUUID(), TimerTask.USER_TIMER, 3, 1);
    }

    private final TimerProcessorTest.ManualClock clock = new TimerProcessorTest.ManualClock();
    private final TimerProcessor processor = new TimerProcessor(clock, Duration.ofSeconds(1));
    private final List<Long> fired = new CopyOnWriteArrayList<>();

    {
        processor.setHandler(t -> fired.add(t.taskId()));
    }

    @Test
    void scheduleIfAbsentRefusesWhatTheHeapHoldsAndAcceptsWhatItDoesNot() {
        assertTrue(processor.scheduleIfAbsent(timer(0, 1)));
        assertFalse(processor.scheduleIfAbsent(timer(0, 1)));
        assertTrue(processor.scheduleIfAbsent(timer(0, 2)));
        assertTrue(processor.scheduleIfAbsent(timer(1, 1)), "task ids are per shard: (1, 1) is not (0, 1)");
    }

    @Test
    void scheduleItselfAddsATimerOnlyOnce() {
        processor.schedule(timer(0, 1));
        processor.schedule(timer(0, 1)); // e.g. a post-commit push that was paused while the rescan found the row
        clock.advance(Duration.ofSeconds(2));
        processor.runDue();
        assertEquals(List.of(1L), fired);
    }

    @Test
    void aFiredTimerIsForgottenSoARowThatReturnsCanBeScheduledAgain() {
        processor.schedule(timer(0, 1));
        clock.advance(Duration.ofSeconds(2));
        processor.runDue();
        assertTrue(processor.scheduleIfAbsent(timer(0, 1)), "it fired; a row still in the table is new work");
    }

    @Test
    void aTimerWhoseHandlerFailedIsStillKnownWhileItWaitsForItsRetry() {
        processor.setHandler(t -> {
            throw new IllegalStateException("fails");
        });
        processor.schedule(timer(0, 1));
        clock.advance(Duration.ofSeconds(2));
        processor.runDue(); // fails, re-added for after the retry delay
        assertFalse(processor.scheduleIfAbsent(timer(0, 1)));
    }

    @Test
    void aDroppedShardIsRefusedAndForgotten() {
        processor.schedule(timer(0, 1));
        processor.dropShard(0);
        assertFalse(processor.scheduleIfAbsent(timer(0, 2)));
        processor.loadShard(0, List.of());
        assertTrue(processor.scheduleIfAbsent(timer(0, 1)), "the dropped timer is no longer known");
    }
}
