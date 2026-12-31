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

    @Test
    void aShardDroppedAndReloadedWhileItsHandlerRunsKeepsItsNewEntryKnown() {
        TimerTask t = timer(0, 1);
        TimerTask later = new TimerTask(0, 1, T0.plusSeconds(100), t.workflowId(), t.runId(), t.kind(), t.startedEventId(), t.attempt());
        processor.schedule(t);
        clock.advance(Duration.ofSeconds(2));
        var once = new java.util.concurrent.atomic.AtomicBoolean();
        processor.setHandler(x -> { // the shard is lost and regained while the handler is in flight
            if (once.compareAndSet(false, true)) {
                processor.dropShard(0);
                processor.loadShard(0, List.of(later)); // same key, due much later: still waiting after this pass
            }
        });
        processor.runDue();
        assertFalse(processor.scheduleIfAbsent(later), "the reloaded entry is in the heap; the finished handler must not forget it");
        assertEquals(List.of(1L), processor.pendingTaskIds(0));
    }

    @Test
    void aReloadOfTheIdenticalRowWhileItsHandlerRunsIsNotForgottenEither() {
        TimerTask t = new TimerTask(0, 1, T0.plusSeconds(1), "wf", UUID.randomUUID(), TimerTask.USER_TIMER, 3, 1);
        processor.schedule(t);
        clock.advance(Duration.ofSeconds(2));
        var once = new java.util.concurrent.atomic.AtomicBoolean();
        processor.setHandler(x -> {
            if (once.compareAndSet(false, true)) {
                processor.dropShard(0);
                processor.loadShard(0, List.of(t)); // an equal TimerTask: the entry is equal by value, not the same entry
            }
        });
        processor.runDue(); // the reloaded entry is due too and fires in this pass; afterwards nothing is left
        assertEquals(List.of(), processor.pendingTaskIds(0));
        assertTrue(processor.scheduleIfAbsent(t), "both entries finished: the key is free");
    }

    @Test
    void aFailingHandlerWhoseShardWasReloadedDoesNotAddASecondEntry() {
        TimerTask t = timer(0, 1);
        processor.schedule(t);
        clock.advance(Duration.ofSeconds(2));
        processor.setHandler(x -> {
            processor.dropShard(0);
            processor.loadShard(0, List.of(t));
            throw new IllegalStateException("fails after the reload");
        });
        processor.runDue();
        assertEquals(List.of(1L), processor.pendingTaskIds(0), "one entry, not the reloaded one plus a retry");
    }
}
