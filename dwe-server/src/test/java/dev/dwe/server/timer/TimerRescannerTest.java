package dev.dwe.server.timer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.event.Event;
import dev.dwe.server.DbTest;
import dev.dwe.server.history.AppendRequest;
import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.history.NewTimer;
import dev.dwe.server.history.StateExtras;
import dev.dwe.server.history.TimerTask;
import dev.dwe.server.shard.ShardBootstrap;
import dev.dwe.server.shard.ShardContext;
import dev.dwe.server.shard.ShardLeaseRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * ADR-031. The timer rows are written by the real store; the processor never hears about them (that is the lost push),
 * and the rescan, driven by a clock the test moves, has to find them.
 */
class TimerRescannerTest extends DbTest {

    private static final Instant T = Instant.parse("2026-01-02T03:04:05Z");

    private HistoryStore store;
    private ShardContext shard;
    private UUID runId;
    private long nextEvent = 3;
    private final TimerProcessorTest.ManualClock clock = new TimerProcessorTest.ManualClock();
    private final TimerProcessor processor = new TimerProcessor(clock, Duration.ofSeconds(1));
    private final List<Long> fired = new ArrayList<>();

    @BeforeEach
    void aRunOnAShardThisServerOwns() {
        clock.now = T;
        new ShardBootstrap(dataSource).bootstrap(1);
        var lease = new ShardLeaseRepository(dataSource, Duration.ofSeconds(30), Duration.ofSeconds(2)).acquire(0, "owner-a", null).orElseThrow();
        shard = ShardContext.of(lease);
        store = new HistoryStore(dataSource);
        runId = UUID.randomUUID();
        store.start(shard, new StartWorkflowRequest("wf", "placeOrder", "orders", TextNode.valueOf("in"), null, null), runId, T);
        // like the real handlers: act, and consume the timer's own row
        processor.setHandler(t -> {
            fired.add(t.taskId());
            jdbc.update("DELETE FROM timer_tasks WHERE shard_id = ? AND task_id = ?", t.shardId(), t.taskId());
        });
    }

    /** Writes one timer row and returns what the store handed back: the part the services would have pushed, which these tests drop. */
    private TimerTask writeTimer(Instant fireAt) {
        long id = nextEvent++;
        var result = store.append(shard, new AppendRequest("wf", runId, id,
                List.of(new Event.TimerStarted(id, T, "t" + id, Duration.ofSeconds(1))), List.of(), List.of(), null,
                StateExtras.none().withNewTimers(new NewTimer(TimerTask.USER_TIMER, fireAt, id, 1))));
        return result.timers().get(0);
    }

    private TimerRescanner rescanner(Set<Integer> owned, Duration grace, int batch) {
        return new TimerRescanner(store, processor, () -> owned, clock, grace, Duration.ofSeconds(1), batch);
    }

    @Test
    void aTimerWhoseScheduleWasLostIsFoundOnceItIsOverdueByTheGraceAndFiresOnce() {
        TimerTask lost = writeTimer(T.plusSeconds(5));
        var rescanner = rescanner(Set.of(0), Duration.ofSeconds(2), 100);

        clock.now = T.plusSeconds(6); // due, but inside the grace: the heap path would have fired it
        assertEquals(0, rescanner.rescanOnce());
        clock.now = T.plusSeconds(7); // overdue by exactly the grace
        assertEquals(1, rescanner.rescanOnce());
        processor.runDue();

        assertEquals(List.of(lost.taskId()), fired);
        assertEquals(0, rescanner.rescanOnce(), "it is in the heap or fired: not scheduled a second time");
    }

    @Test
    void aTimerTheHeapAlreadyHoldsIsNotScheduledAgain() {
        TimerTask held = writeTimer(T.plusSeconds(5));
        processor.schedule(held);
        clock.now = T.plusSeconds(60);

        assertEquals(0, rescanner(Set.of(0), Duration.ZERO, 100).rescanOnce());
        processor.runDue();

        assertEquals(List.of(held.taskId()), fired, "one heap entry, one firing");
    }

    @Test
    void aShardThisServerLostIsNotRescanned() {
        writeTimer(T.plusSeconds(5));
        clock.now = T.plusSeconds(60);

        assertEquals(0, rescanner(Set.of(), Duration.ZERO, 100).rescanOnce(), "not in the owned set");
        processor.dropShard(0);
        assertEquals(0, rescanner(Set.of(0), Duration.ZERO, 100).rescanOnce(), "dropped from the processor: refused even if a pass still lists it");
        processor.runDue();
        assertTrue(fired.isEmpty());
    }

    @Test
    void dueIsDecidedByTheInjectedClockNotTheDatabase() {
        writeTimer(T.minusSeconds(3600)); // a year-2026 timestamp: the database's now() is far past it
        clock.now = T.minusSeconds(7200);

        assertEquals(0, rescanner(Set.of(0), Duration.ZERO, 100).rescanOnce(), "not due by the injected clock, however late the database thinks it is");
    }

    @Test
    void rowsThatKeepFailingDoNotHideNewerOnesBehindThem() {
        List<TimerTask> rows = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            rows.add(writeTimer(T.plusSeconds(1 + i)));
        }
        Map<Long, Integer> attempts = new HashMap<>();
        processor.setHandler(t -> {
            attempts.merge(t.taskId(), 1, Integer::sum);
            if (rows.indexOf(t) < 3) {
                throw new IllegalStateException("this timer always fails");
            }
        });
        var rescanner = rescanner(Set.of(0), Duration.ZERO, 2); // a batch of 2: the first three rows are the failing ones
        clock.now = T.plusSeconds(60);

        for (int pass = 0; pass < 3; pass++) {
            rescanner.rescanOnce();
            processor.runDue();
        }

        // runDue stops at the first failure of a pass, so what the rescan controls is whether a row reaches the heap
        var inHeap = processor.pendingTaskIds(0);
        assertTrue(inHeap.contains(rows.get(4).taskId()), "the newest row was scheduled within ceil(5 / 2) passes: heap=" + inHeap + " attempts=" + attempts);
        assertTrue(inHeap.contains(rows.get(3).taskId()));
    }

    @Test
    void theRescanQueryCanUseTheFireTimeIndex() throws Exception {
        writeTimer(T.plusSeconds(5));
        String sql = HistoryStore.TIMERS_DUE_SQL;
        for (String literal : new String[] {"0", "'2030-01-01T00:00:00Z'", "'2000-01-01T00:00:00Z'", "0", "10"}) {
            sql = sql.replaceFirst("\\?", literal);
        }
        try (var c = dataSource.getConnection(); var st = c.createStatement()) {
            st.execute("SET enable_seqscan = off"); // a one-row table would otherwise be scanned
            var plan = new StringBuilder();
            try (var rs = st.executeQuery("EXPLAIN " + sql)) {
                while (rs.next()) {
                    plan.append(rs.getString(1)).append('\n');
                }
            }
            assertTrue(plan.toString().contains("ix_timer_fire"), "the query should use ix_timer_fire:\n" + plan);
        }
    }

    @Test
    void oneShardFailingDoesNotStopTheOthersFromBeingScanned() {
        var failing = new java.util.concurrent.atomic.AtomicInteger();
        var calls = new java.util.ArrayList<Integer>();
        var history = new HistoryStore(dataSource) {
            @Override
            public java.util.List<TimerTask> loadTimersDueBy(int shardId, Instant cutoff, TimerTask after, int limit) {
                calls.add(shardId);
                if (shardId == 0) {
                    failing.incrementAndGet();
                    throw new IllegalStateException("shard 0 unreadable");
                }
                return java.util.List.of();
            }
        };
        var rescanner = new TimerRescanner(history, processor, () -> new java.util.LinkedHashSet<>(java.util.List.of(0, 1, 2)), clock,
                Duration.ZERO, Duration.ofSeconds(1), 10);
        rescanner.rescanOnce();
        assertTrue(calls.containsAll(java.util.List.of(0, 1, 2)), "shards 1 and 2 were scanned although 0 threw: " + calls);
    }
}
