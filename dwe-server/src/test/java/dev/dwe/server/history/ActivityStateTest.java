package dev.dwe.server.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.ActivityTimeouts;
import dev.dwe.common.IdempotencyKey;
import dev.dwe.common.RetryPolicy;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.event.Event;
import dev.dwe.server.DbTest;
import dev.dwe.server.shard.ShardBootstrap;
import dev.dwe.server.shard.ShardContext;
import dev.dwe.server.shard.ShardLease;
import dev.dwe.server.shard.ShardLeaseRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * ADR-018: every transition of an activity is a compare-and-set on (attempt, state) in the same
 * transaction as the writes it belongs with, fenced on range_id, rolled back on zero rows.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ActivityStateTest extends DbTest {

    private static final Instant T = Instant.parse("2026-01-02T03:04:05Z");
    private static final long SCHEDULED_ID = 5;

    private ShardLease lease;
    private ShardContext shard;
    private HistoryStore store;
    private UUID runId;

    @BeforeEach
    void aRunWithOneScheduledActivity() {
        new ShardBootstrap(dataSource).bootstrap(1);
        var leases = new ShardLeaseRepository(dataSource, Duration.ofSeconds(30), Duration.ofSeconds(2));
        lease = leases.acquire(0, "owner-a", null).orElseThrow();
        shard = ShardContext.of(lease);
        store = new HistoryStore(dataSource);
        runId = UUID.randomUUID();
        var started = store.start(shard,
                new StartWorkflowRequest("order-1", "placeOrder", "orders", TextNode.valueOf("in"), null, null), runId, T);
        store.append(shard, new AppendRequest("order-1", runId, 3,
                List.of(new Event.WorkflowTaskStarted(3, T, 2, "w")), List.of(), List.of(started.tasks().get(0).taskId()), null));
        store.append(shard, new AppendRequest("order-1", runId, 4,
                List.of(new Event.WorkflowTaskCompleted(4, T, 2), scheduledEvent()),
                List.of(new NewTransferTask(TransferTask.ACTIVITY, SCHEDULED_ID, "orders")), List.of(), null,
                StateExtras.none()
                        .withNewActivities(new NewActivity(SCHEDULED_ID))
                        .withNewTimers(new NewTimer(TimerTask.ACTIVITY_SCHEDULE_TO_START, T.plusSeconds(10), SCHEDULED_ID, 1))));
    }

    private static Event scheduledEvent() {
        return new Event.ActivityTaskScheduled(SCHEDULED_ID, T, "charge", TextNode.valueOf("x"),
                new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), 3),
                new ActivityTimeouts(Duration.ofSeconds(10), Duration.ofSeconds(60)), "orders");
    }

    private ActivityTransition transition(int fromState, int fromAttempt, int toState, int toAttempt) {
        return new ActivityTransition(SCHEDULED_ID, fromState, fromAttempt, toState, toAttempt, T, "worker-1");
    }

    private StateChange change(StateExtras extras) {
        return new StateChange("order-1", runId, null, List.of(), List.of(), extras);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private int attempt() {
        return count("SELECT attempt FROM activity_state");
    }

    private int state() {
        return count("SELECT state FROM activity_state");
    }

    @Test
    void schedulingCreatesTheActivityRowAndItsScheduleToStartTimerInTheSameTransaction() {
        assertEquals(1, attempt());
        assertEquals(ActivityRow.SCHEDULED, state());
        assertEquals(IdempotencyKey.of(runId, SCHEDULED_ID),
                jdbc.queryForObject("SELECT idempotency_key FROM activity_state", String.class));
        assertEquals(1, count("SELECT count(*) FROM timer_tasks WHERE kind = 1 AND started_event_id = ? AND attempt = 1", SCHEDULED_ID));
    }

    @Test
    void aTransitionAppliesOnlyWhenAttemptAndStateBothMatch() {
        store.change(shard, change(StateExtras.none().withTransitions(transition(ActivityRow.SCHEDULED, 1, ActivityRow.STARTED, 1))));

        assertEquals(ActivityRow.STARTED, state());
        assertEquals("worker-1", jdbc.queryForObject("SELECT worker_id FROM activity_state", String.class));
        assertNotNull(jdbc.queryForObject("SELECT started_at FROM activity_state", java.sql.Timestamp.class));
    }

    @Test
    void aWrongStateOrAWrongAttemptIsRefusedAndTheWholeChangeRollsBack() {
        var wrongState = change(StateExtras.none()
                .withTransitions(transition(ActivityRow.STARTED, 1, ActivityRow.CLOSED, 1))
                .withNewTimers(new NewTimer(TimerTask.ACTIVITY_START_TO_CLOSE, T.plusSeconds(60), SCHEDULED_ID, 1)));
        var wrongAttempt = change(StateExtras.none()
                .withTransitions(transition(ActivityRow.SCHEDULED, 2, ActivityRow.STARTED, 2))
                .withNewTimers(new NewTimer(TimerTask.ACTIVITY_START_TO_CLOSE, T.plusSeconds(60), SCHEDULED_ID, 2)));

        assertThrows(ActivityConflictException.class, () -> store.change(shard, wrongState));
        assertThrows(ActivityConflictException.class, () -> store.change(shard, wrongAttempt));

        assertEquals(ActivityRow.SCHEDULED, state());
        assertEquals(1, attempt());
        assertEquals(0, count("SELECT count(*) FROM timer_tasks WHERE kind = 2"), "the timer rolled back with the refused transition");
    }

    @Test
    void theIdempotencyKeyIsTheSameOnEveryAttempt() {
        String key = IdempotencyKey.of(runId, SCHEDULED_ID);
        store.change(shard, change(StateExtras.none().withTransitions(transition(ActivityRow.SCHEDULED, 1, ActivityRow.STARTED, 1))));
        store.change(shard, change(StateExtras.none().withTransitions(transition(ActivityRow.STARTED, 1, ActivityRow.BACKOFF, 2))));
        store.change(shard, change(StateExtras.none().withTransitions(transition(ActivityRow.BACKOFF, 2, ActivityRow.SCHEDULED, 2))));
        store.change(shard, change(StateExtras.none().withTransitions(transition(ActivityRow.SCHEDULED, 2, ActivityRow.STARTED, 2))));

        assertEquals(2, attempt());
        assertEquals(key, jdbc.queryForObject("SELECT idempotency_key FROM activity_state", String.class));
        assertEquals(key, store.loadActivity(0, "order-1", runId, SCHEDULED_ID).orElseThrow().idempotencyKey());
    }

    @Test
    void aTransitionFromAStaleOwnerIsFencedAndLeavesNothing() {
        var stale = new ShardContext(0, lease.rangeId() + 1, shard.taskIds(), shard.writeLock());

        assertThrows(FencedException.class, () -> store.change(stale,
                change(StateExtras.none().withTransitions(transition(ActivityRow.SCHEDULED, 1, ActivityRow.STARTED, 1)))));

        assertEquals(ActivityRow.SCHEDULED, state());
    }

    /**
     * A completion and a start-to-close retry race for the same attempt. Two ShardContexts stand for
     * two owners that both pass the fence (a share lock does not exclude another share lock); only the
     * activity row's compare-and-set can decide, so exactly one may win and the loser leaves nothing.
     */
    @Test
    void aCompletionAndARetryRacingForTheSameAttemptHaveExactlyOneWinner() throws Exception {
        store.change(shard, change(StateExtras.none().withTransitions(transition(ActivityRow.SCHEDULED, 1, ActivityRow.STARTED, 1))));
        var pausable = new PausableDataSource(dataSource);
        var store1 = new HistoryStore(pausable);
        var store2 = new HistoryStore(dataSource);
        var owner2 = new ShardContext(0, lease.rangeId(), new dev.dwe.server.shard.TaskIdAllocator(lease.rangeId()), new java.util.concurrent.locks.ReentrantLock());
        var pause = pausable.pauseNextCommit();

        // A: the completion, frozen at commit after taking the activity row lock.
        CompletableFuture<Object> completion = CompletableFuture.supplyAsync(() -> {
            try {
                store1.append(shard, new AppendRequest("order-1", runId, 6,
                        List.of(new Event.ActivityTaskStarted(6, T, SCHEDULED_ID, 1, "worker-1"),
                                new Event.ActivityTaskCompleted(7, T, SCHEDULED_ID, TextNode.valueOf("ok"))),
                        List.of(), List.of(), null,
                        StateExtras.none().withTransitions(transition(ActivityRow.STARTED, 1, ActivityRow.CLOSED, 1))));
                return "completed";
            } catch (ActivityConflictException lost) {
                return "lost";
            }
        });
        pause.awaitReached();

        // B: the retry decision for the same attempt, from the other owner. It must block on the row.
        CompletableFuture<Object> retry = CompletableFuture.supplyAsync(() -> {
            try {
                store2.change(owner2, change(StateExtras.none()
                        .withTransitions(transition(ActivityRow.STARTED, 1, ActivityRow.BACKOFF, 2))
                        .withNewTimers(new NewTimer(TimerTask.ACTIVITY_RETRY, T.plusSeconds(1), SCHEDULED_ID, 2))));
                return "retried";
            } catch (ActivityConflictException lost) {
                return "lost";
            }
        });
        awaitLockWait();
        assertTrue(!retry.isDone(), "the retry must be waiting for the row, not decided");

        pause.release();

        assertEquals("completed", completion.get(10, TimeUnit.SECONDS));
        assertEquals("lost", retry.get(10, TimeUnit.SECONDS));
        assertEquals(ActivityRow.CLOSED, state());
        assertEquals(1, attempt());
        assertEquals(0, count("SELECT count(*) FROM timer_tasks WHERE kind = 3"), "the loser's retry timer must not exist");
        assertEquals(1, count("SELECT count(*) FROM history_events WHERE event_type = 22"), "the outcome was recorded once");
    }

    private void awaitLockWait() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'"
                + " AND query LIKE 'UPDATE activity_state%'", Integer.class) == 0) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("the second transition never waited on the activity row");
            }
            Thread.sleep(20);
        }
    }

    @Test
    void anActivityRowIsReadableAndAbsentForAnUnknownActivity() {
        var row = store.loadActivity(0, "order-1", runId, SCHEDULED_ID).orElseThrow();
        assertEquals(1, row.attempt());
        assertEquals(ActivityRow.SCHEDULED, row.state());
        assertNull(row.workerId());
        assertTrue(store.loadActivity(0, "order-1", runId, 999).isEmpty());
    }
}
