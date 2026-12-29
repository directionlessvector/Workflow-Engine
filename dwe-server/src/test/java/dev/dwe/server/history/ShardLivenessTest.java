package dev.dwe.server.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.server.DbTest;
import dev.dwe.server.shard.ShardBootstrap;
import dev.dwe.server.shard.ShardContext;
import dev.dwe.server.shard.ShardLease;
import dev.dwe.server.shard.ShardLeaseRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Liveness: a lease UPDATE queued on the shard row must not be starved by a stream of overlapping
 * {@code FOR SHARE} holders, and {@code lock_timeout} does not rescue it (it bounds one wait, and
 * a waiter that keeps being overtaken never reaches the point where it times out). The failure
 * mode is a hang, so the test has a hard timeout.
 */
class ShardLivenessTest extends DbTest {

    private static final int WRITERS = 8;

    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void aSelfRolloverAcquireSucceedsWhileEightWritersKeepWriting() throws Exception {
        new ShardBootstrap(dataSource).bootstrap(1);
        var leases = new ShardLeaseRepository(dataSource, Duration.ofSeconds(30), Duration.ofSeconds(2));
        ShardLease lease = leases.acquire(0, "owner-a", null).orElseThrow();
        ShardContext shard = ShardContext.of(lease);
        var store = new HistoryStore(dataSource);

        ExecutorService writers = Executors.newFixedThreadPool(WRITERS);
        AtomicBoolean stop = new AtomicBoolean();
        AtomicInteger committed = new AtomicInteger();
        AtomicInteger fenced = new AtomicInteger();
        List<Future<?>> running = new ArrayList<>();
        for (int w = 0; w < WRITERS; w++) {
            int id = w;
            running.add(writers.submit(() -> {
                int n = 0;
                while (!stop.get()) {
                    try {
                        store.start(shard, new StartWorkflowRequest(
                                "w" + id + "-" + n++, "t", "q", TextNode.valueOf("x"), null, null),
                                UUID.randomUUID(), Instant.now());
                        committed.incrementAndGet();
                    } catch (FencedException e) {
                        fenced.incrementAndGet();
                        return; // the rollover moved the shard: this owner's range is stale
                    }
                }
                return;
            }));
        }
        try {
            while (committed.get() < 50) { // writers are demonstrably busy before the acquire starts
                Thread.sleep(10);
            }

            long start = System.nanoTime();
            // No MVCC trick here: the lease is live, so only the owner's own rollover may take it.
            var rolled = leases.acquire(0, "owner-a", lease.rangeId(), Duration.ofSeconds(2));
            long millis = (System.nanoTime() - start) / 1_000_000;

            assertTrue(rolled.isPresent(), "the rollover acquire was refused");
            assertEquals(2, rolled.get().rangeId());
            assertTrue(millis < 5_000, "the acquire waited " + millis + "ms behind the writers");
        } finally {
            stop.set(true);
            for (Future<?> f : running) {
                f.get(30, TimeUnit.SECONDS);
            }
            writers.shutdownNow();
        }
        assertTrue(fenced.get() > 0 || committed.get() > 50, "the writers did run");
    }
}
