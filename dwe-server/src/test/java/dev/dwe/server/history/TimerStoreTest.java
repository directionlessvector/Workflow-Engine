package dev.dwe.server.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Timer rows are written, consumed and cancelled inside the same fenced transaction as the state they belong to. */
class TimerStoreTest extends DbTest {

    private static final Instant T = Instant.parse("2026-01-02T03:04:05Z");

    private ShardLease lease;
    private ShardContext shard;
    private HistoryStore store;
    private UUID runId;

    @BeforeEach
    void aStartedRun() {
        new ShardBootstrap(dataSource).bootstrap(1);
        var leases = new ShardLeaseRepository(dataSource, Duration.ofSeconds(30), Duration.ofSeconds(2));
        lease = leases.acquire(0, "owner-a", null).orElseThrow();
        shard = ShardContext.of(lease);
        store = new HistoryStore(dataSource);
        runId = UUID.randomUUID();
        store.start(shard, new StartWorkflowRequest("order-1", "placeOrder", "orders", TextNode.valueOf("in"), null, null), runId, T);
    }

    private int timers() {
        return jdbc.queryForObject("SELECT count(*) FROM timer_tasks", Integer.class);
    }

    private AppendRequest appendWithTimer(long expectedNext, NewTimer timer) {
        return new AppendRequest("order-1", runId, expectedNext,
                List.of(new Event.TimerStarted(expectedNext, T, "t0", Duration.ofSeconds(5))),
                List.of(), List.of(), null, StateExtras.none().withNewTimers(timer));
    }

    @Test
    void aTimerIsWrittenWithTheEventThatStartsItAndComesBackForTheProcessor() {
        var fireAt = T.plusSeconds(5);

        AppendResult result = store.append(shard, appendWithTimer(3, new NewTimer(TimerTask.USER_TIMER, fireAt, 3, 1)));

        assertEquals(1, result.timers().size());
        TimerTask timer = result.timers().get(0);
        assertEquals(TimerTask.USER_TIMER, timer.kind());
        assertEquals(fireAt, timer.fireAt());
        assertEquals(3, timer.startedEventId());
        assertEquals("order-1", timer.workflowId());
        assertEquals(1, timers());
        assertEquals(timer.taskId(), jdbc.queryForObject("SELECT task_id FROM timer_tasks", Long.class));
    }

    @Test
    void timerIdsComeFromTheShardsRangePrefixedAllocator() {
        var result = store.append(shard, appendWithTimer(3, new NewTimer(TimerTask.USER_TIMER, T.plusSeconds(5), 3, 1)));

        assertEquals(lease.rangeId(), result.timers().get(0).taskId() >> 24);
    }

    @Test
    void aStaleAppendLeavesNoTimerBehind() {
        assertThrows(HistoryConflictException.class,
                () -> store.append(shard, appendWithTimer(7, new NewTimer(TimerTask.USER_TIMER, T.plusSeconds(5), 7, 1))));

        assertEquals(0, timers());
    }

    @Test
    void aFencedAppendLeavesNoTimerBehind() {
        var stale = new ShardContext(0, lease.rangeId() + 1, shard.taskIds(), shard.writeLock());

        assertThrows(FencedException.class,
                () -> store.append(stale, appendWithTimer(3, new NewTimer(TimerTask.USER_TIMER, T.plusSeconds(5), 3, 1))));

        assertEquals(0, timers());
    }

    @Test
    void aFiredTimerIsConsumedInTheTransactionThatHandlesIt() {
        TimerTask timer = store.append(shard, appendWithTimer(3, new NewTimer(TimerTask.USER_TIMER, T.plusSeconds(5), 3, 1)))
                .timers().get(0);

        store.append(shard, new AppendRequest("order-1", runId, 4,
                List.of(new Event.TimerFired(4, T, "t0")), List.of(), List.of(), null,
                StateExtras.none().withConsumedTimers(timer.taskId())));

        assertEquals(0, timers());
    }

    @Test
    void consumingATimerThatIsAlreadyGoneRollsEverythingBack() {
        assertThrows(TimerGoneException.class, () -> store.append(shard, new AppendRequest("order-1", runId, 3,
                List.of(new Event.TimerFired(3, T, "t0")), List.of(), List.of(), null,
                StateExtras.none().withConsumedTimers(123456789L))));

        assertEquals(3, jdbc.queryForObject("SELECT next_event_id FROM workflow_executions", Long.class));
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM history_events", Integer.class));
    }

    @Test
    void timersCanBeCancelledByKindAndStartingEvent() {
        store.append(shard, appendWithTimer(3, new NewTimer(TimerTask.ACTIVITY_START_TO_CLOSE, T.plusSeconds(60), 3, 1)));

        store.change(shard, new StateChange("order-1", runId, null, List.of(), List.of(),
                StateExtras.none().withCancelTimers(new TimerSelector(TimerTask.ACTIVITY_START_TO_CLOSE, 3))));

        assertEquals(0, timers());
    }

    @Test
    void everyTimerOfTheShardCanBeReloadedInFireOrder() {
        store.append(shard, appendWithTimer(3, new NewTimer(TimerTask.USER_TIMER, T.plusSeconds(30), 3, 1)));
        store.change(shard, new StateChange("order-1", runId, null, List.of(), List.of(),
                StateExtras.none().withNewTimers(new NewTimer(TimerTask.USER_TIMER, T.plusSeconds(10), 3, 1))));

        List<TimerTask> loaded = store.loadTimers(0);

        assertEquals(2, loaded.size());
        assertEquals(T.plusSeconds(10), loaded.get(0).fireAt());
        assertTrue(loaded.get(0).fireAt().isBefore(loaded.get(1).fireAt()));
    }

    @Test
    void aChangeConditionalOnNextEventIdAndTheFailureCountRefusesAMovedRun() {
        var moved = new StateChange("order-1", runId, 99L, List.of(), List.of(), StateExtras.none().withWtFailures(0, 1));
        var wrongCount = new StateChange("order-1", runId, 3L, List.of(), List.of(), StateExtras.none().withWtFailures(4, 5));

        assertThrows(HistoryConflictException.class, () -> store.change(shard, moved));
        assertThrows(HistoryConflictException.class, () -> store.change(shard, wrongCount));

        store.change(shard, new StateChange("order-1", runId, 3L, List.of(), List.of(), StateExtras.none().withWtFailures(0, 1)));
        assertEquals(1, jdbc.queryForObject("SELECT wt_failures FROM workflow_executions", Integer.class));
    }
}
