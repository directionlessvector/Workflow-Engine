package dev.dwe.server.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.server.DbTest;
import dev.dwe.server.matching.MatchingService;
import dev.dwe.server.service.WorkflowService;
import dev.dwe.server.shard.ShardContext;
import dev.dwe.server.shard.ShardLeaseRepository;
import dev.dwe.server.shard.ShardManager;
import dev.dwe.server.shard.ShardNotOwnedException;
import dev.dwe.server.shard.ShardRouter;
import dev.dwe.server.timer.TimerProcessor;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;

/** What a server does the moment it stops owning a shard (ADR-025): it relinquishes the shard, not the process. */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class RelinquishTest extends DbTest {

    private static final Duration TTL = Duration.ofSeconds(30);
    private static final long SECOND = 1_000_000_000L;

    @Autowired
    ShardLeaseRepository leases;

    @Autowired
    HistoryStore history;

    @Autowired
    MatchingService matching;

    @Autowired
    WorkflowService service;

    private final ShardRouter router = new ShardRouter(2);
    private final AtomicLong nanos = new AtomicLong();
    private final ExecutorService threads = Executors.newCachedThreadPool();
    private ShardManager server;

    @AfterEach
    void cleanUp() {
        threads.shutdownNow();
        if (server != null) {
            server.stop();
        }
    }

    private ShardManager twoShardServer(boolean selfFence) {
        server = new ShardManager(new dev.dwe.server.shard.ShardBootstrap(dataSource), leases, history, matching,
                new TimerProcessor(Clock.systemUTC(), Duration.ofSeconds(1)), false, 2, 1, TTL, Duration.ofHours(1),
                Duration.ofHours(1), selfFence, Duration.ofSeconds(5), nanos::get);
        server.start();
        assertEquals(java.util.Set.of(0, 1), server.ownedShardIds());
        return server;
    }

    private String idOnShard(int shard, int skip) {
        for (int i = 0; ; i++) {
            String id = "wf-" + i;
            if (router.shardOf(id) == shard && skip-- == 0) {
                return id;
            }
        }
    }

    private static StartWorkflowRequest request(String id) {
        return new StartWorkflowRequest(id, "placeOrder", "orders", TextNode.valueOf("in"), null, null);
    }

    private static HistoryStore countingStore(javax.sql.DataSource real, AtomicInteger connections) {
        javax.sql.DataSource counting = (javax.sql.DataSource) Proxy.newProxyInstance(
                RelinquishTest.class.getClassLoader(), new Class<?>[] {javax.sql.DataSource.class}, (p, m, a) -> {
                    if (m.getName().equals("getConnection")) {
                        connections.incrementAndGet();
                    }
                    try {
                        return m.invoke(real, a);
                    } catch (java.lang.reflect.InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        return new HistoryStore(counting);
    }

    private TransferTask taskOn(int shard, long id) {
        return new TransferTask(shard, id, TransferTask.WORKFLOW, "wf", UUID.randomUUID(), 2, "orders");
    }

    @Test
    void afterALossNewWritesAreRejectedWithoutTouchingTheDatabase() {
        var s = twoShardServer(false);
        String id = idOnShard(0, 0);
        ShardContext held = s.shardFor(id);

        s.relinquish(0, "test");

        var connections = new AtomicInteger();
        assertThrows(ShardNotOwnedException.class,
                () -> countingStore(dataSource, connections).start(held, request(id), UUID.randomUUID(), Instant.now()));
        assertEquals(0, connections.get(), "a write on a lost shard must not even take a connection");
        assertThrows(ShardNotOwnedException.class, () -> s.shardFor(id));
    }

    @Test
    void everyWritePathRefusesALostShardBeforeTakingAConnection() {
        var s = twoShardServer(false);
        ShardContext held = s.shardFor(idOnShard(0, 0));
        s.relinquish(0, "test");
        var connections = new AtomicInteger();
        var store = countingStore(dataSource, connections);
        UUID run = UUID.randomUUID();

        assertThrows(ShardNotOwnedException.class,
                () -> store.append(held, new AppendRequest("wf", run, 3,
                        List.of(new dev.dwe.common.event.Event.WorkflowTaskStarted(3, Instant.now(), 2, "w")), List.of(), List.of(), null, StateExtras.none())));
        assertThrows(ShardNotOwnedException.class,
                () -> store.change(held, new StateChange("wf", run, null, List.of(), List.of(), StateExtras.none())));

        assertEquals(0, connections.get());
    }

    @Test
    void relinquishingForgetsTheShardsTimersAndKeepsTheOthers() {
        var timers = new TimerProcessor(Clock.systemUTC(), Duration.ofSeconds(1));
        server = new ShardManager(new dev.dwe.server.shard.ShardBootstrap(dataSource), leases, history, matching, timers, false, 2, 1,
                TTL, Duration.ofHours(1), Duration.ofHours(1), false, Duration.ofSeconds(5), nanos::get);
        server.start();
        timers.schedule(new TimerTask(0, 1, Instant.now().plusSeconds(60), "wf", UUID.randomUUID(), TimerTask.USER_TIMER, 5, 0));
        timers.schedule(new TimerTask(1, 2, Instant.now().plusSeconds(90), "wf2", UUID.randomUUID(), TimerTask.USER_TIMER, 5, 0));

        server.relinquish(0, "test");

        assertTrue(timers.nextFireAt().orElseThrow().isAfter(Instant.now().plusSeconds(80)), "shard 0's timer must be gone");
        timers.schedule(new TimerTask(0, 3, Instant.now().plusSeconds(10), "wf", UUID.randomUUID(), TimerTask.USER_TIMER, 6, 0));
        assertTrue(timers.nextFireAt().orElseThrow().isAfter(Instant.now().plusSeconds(80)), "and a late schedule for it is refused");
    }

    @Test
    void aWriteAlreadyPastTheFenceCommitsAndOneBeforeItFails() throws Exception {
        var s = twoShardServer(false);
        String first = idOnShard(0, 0);
        String second = idOnShard(0, 1);
        ShardContext held = s.shardFor(first);
        var gate = new PausableDataSource(dataSource);
        var pause = gate.pauseNextCommit();

        CompletableFuture<?> pastTheFence = CompletableFuture.runAsync(
                () -> new HistoryStore(gate).start(held, request(first), UUID.randomUUID(), Instant.now()), threads);
        pause.awaitReached(); // fence taken, row inserted, commit frozen
        CompletableFuture<?> behindIt = CompletableFuture.runAsync(
                () -> new HistoryStore(dataSource).start(held, request(second), UUID.randomUUID(), Instant.now()), threads);
        Thread.sleep(300); // it is now queued on the in-process lock

        s.relinquish(0, "test");
        pause.release();

        pastTheFence.get(10, TimeUnit.SECONDS); // committed: its owner still held the shard at the fence
        var e = assertThrows(java.util.concurrent.ExecutionException.class, () -> behindIt.get(10, TimeUnit.SECONDS));
        assertTrue(e.getCause() instanceof ShardNotOwnedException, "the queued write must fail: " + e.getCause());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM workflow_executions", Integer.class));
        assertEquals(first, jdbc.queryForObject("SELECT workflow_id FROM workflow_executions", String.class));
    }

    @Test
    void aTaskCannotBeRequeuedForALostShard() {
        var s = twoShardServer(false);
        matching.push(taskOn(0, 1));
        matching.push(taskOn(1, 2));
        assertEquals(2, matching.pending(TransferTask.WORKFLOW, "orders"));

        s.relinquish(0, "test");
        assertEquals(1, matching.pending(TransferTask.WORKFLOW, "orders"), "the lost shard's queued task is dropped");

        matching.push(taskOn(0, 3)); // what a requeue after a failed start does
        assertEquals(1, matching.pending(TransferTask.WORKFLOW, "orders"), "and a requeue for it is refused");
    }

    @Autowired
    ShardManager springShards; // the one WorkflowService uses

    @Test
    void aPollThatDrawsATaskOfALostShardIsNotAnErrorAndTheTaskIsDropped() throws Exception {
        springShards.start();
        String id = "order-1";
        history.start(springShards.shardFor(id), request(id), UUID.randomUUID(), Instant.now()).tasks().forEach(matching::push);
        // the race window: the shard is marked lost but the queue has not been purged yet
        springShards.shardFor(id).lost().set(true);

        var polled = service.pollWorkflowTask(new PollTaskRequest("orders", "w"));

        assertTrue(polled.isEmpty());
        assertEquals(0, matching.pending(TransferTask.WORKFLOW, "orders"), "the task is gone, not requeued");
        springShards.stop();
    }

    @Test
    void aFencedTimerIsDroppedNotRetried() {
        var timers = new TimerProcessor(Clock.fixed(Instant.parse("2027-01-01T00:00:00Z"), java.time.ZoneOffset.UTC), Duration.ofSeconds(1));
        var calls = new AtomicInteger();
        timers.setHandler(t -> {
            calls.incrementAndGet();
            throw new FencedException(t.shardId(), 1, 2L);
        });
        timers.schedule(new TimerTask(0, 1, Instant.parse("2026-12-31T00:00:00Z"), "wf", UUID.randomUUID(), TimerTask.USER_TIMER, 5, 0));

        timers.runDue();
        timers.runDue();

        assertEquals(1, calls.get(), "a fenced timer must not be retried");
        assertTrue(timers.nextFireAt().isEmpty(), "and must not stay in the heap");
    }

    @Test
    void aTimerOfALostShardIsNotScheduledAndNotKept() {
        var s = twoShardServer(false);
        var timers = new TimerProcessor(Clock.systemUTC(), Duration.ofSeconds(1));
        timers.loadShard(0, List.of(new TimerTask(0, 1, Instant.now().plusSeconds(60), "wf", UUID.randomUUID(), TimerTask.USER_TIMER, 5, 0)));
        timers.loadShard(1, List.of(new TimerTask(1, 2, Instant.now().plusSeconds(90), "wf2", UUID.randomUUID(), TimerTask.USER_TIMER, 5, 0)));

        timers.dropShard(0);
        timers.schedule(new TimerTask(0, 3, Instant.now().plusSeconds(10), "wf", UUID.randomUUID(), TimerTask.USER_TIMER, 6, 0));

        assertTrue(timers.nextFireAt().orElseThrow().isAfter(Instant.now().plusSeconds(80)), "only shard 1's timer is left");
    }

    @Test
    void theOtherShardsKeepServing() {
        var s = twoShardServer(false);
        String onTwo = idOnShard(1, 0);
        matching.push(taskOn(1, 9));

        s.relinquish(0, "test");

        assertEquals(java.util.Set.of(1), s.ownedShardIds());
        var started = history.start(s.shardFor(onTwo), request(onTwo), UUID.randomUUID(), Instant.now());
        assertFalse(started.tasks().isEmpty(), "shard 1 still accepts writes");
        assertTrue(matching.pending(TransferTask.WORKFLOW, "orders") >= 1, "and keeps its queued tasks");
    }

    @Test
    void aWaitingPollOnALostShardsQueueReturnsEmpty() throws Exception {
        var s = twoShardServer(false);
        var poll = CompletableFuture.supplyAsync(() -> {
            try {
                return matching.poll(TransferTask.WORKFLOW, "orders", Duration.ofSeconds(2));
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        }, threads);
        Thread.sleep(200);

        s.relinquish(0, "test");
        matching.push(taskOn(0, 4)); // arrives after the loss: refused

        assertTrue(poll.get(10, TimeUnit.SECONDS).isEmpty(), "a lost shard's task must not be handed to the waiting poller");
    }

    @Test
    void aFencedWriteMakesTheServerRelinquishTheShard() {
        var s = twoShardServer(false);
        String id = idOnShard(0, 0);
        ShardContext held = s.shardFor(id);
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = 0");
        leases.acquire(0, "someone-else", null).orElseThrow();

        assertThrows(FencedException.class, () -> history.start(held, request(id), UUID.randomUUID(), Instant.now()));

        assertFalse(s.owns(0), "a fencing rejection proves the shard was taken: stop serving it");
        assertTrue(s.owns(1));
    }

    @Test
    void aRejectedRenewalRelinquishesTheShard() {
        var s = twoShardServer(false);
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = 1");
        leases.acquire(1, "someone-else", null).orElseThrow();

        s.renewNow();

        assertFalse(s.owns(1));
        assertTrue(s.owns(0));
    }

    @Test
    void theSelfFenceRelinquishesEveryShardWhoseLeaseCannotBeRenewed() {
        var s = twoShardServer(true);

        nanos.set(26 * SECOND); // no renewal in 26 s of a 30 s lease
        s.checkSelfFenceNow();

        assertEquals(java.util.Set.of(), s.ownedShardIds());
    }
}
