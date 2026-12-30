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
import java.sql.Connection;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Renewal under load (ADR-023). Eight writers keep the shard's fence held almost continuously, each
 * write holding it for {@value #HOLD_MS} ms; a renewal is sent every 250 ms on the lease pool. With the
 * fence as {@code FOR KEY SHARE} no renewal waits for a write. The negative control runs the same load
 * with the Phase 1 fence ({@code FOR SHARE}) and shows the renewals do wait, so the measurement can tell
 * the two apart.
 *
 * <p>The limits are fixed from a measured run on the development machine (see {@code docs/07-progress.md}),
 * not tuned to pass. Correctness over throughput: nothing here relaxes a conditional write.
 */
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class RenewUnderLoadTest extends DbTest {

    private static final int WRITERS = 8;
    private static final int HOLD_MS = 200;
    private static final int RENEW_EVERY_MS = 250;

    /**
     * Slowest allowed single renewal under the real fence: half a hold. A renewal that waits for a write waits for
     * the rest of its hold, which is up to HOLD_MS. First measured run on the development machine: real fence
     * max 35 ms over 117 renewals, Phase 1 fence max 200 ms.
     */
    private static final long MAX_RENEW_MILLIS = HOLD_MS / 2;

    private record Outcome(List<Long> renewMillis, int rejected, int committed) {
        long max() {
            return Collections.max(renewMillis);
        }
    }

    @Test
    void renewalNeverWaitsForAWriteThatHoldsTheFenceOverThirtySeconds() throws Exception {
        Outcome o = run(Duration.ofSeconds(30), false);

        System.out.println("RENEW-LOAD real-fence renewals=" + o.renewMillis().size() + " max=" + o.max() + "ms rejected="
                + o.rejected() + " committed=" + o.committed());
        assertEquals(0, o.rejected(), "a renewal was rejected: the lease would have been lost");
        assertTrue(o.committed() > 50, "the writers must actually have been writing: " + o.committed());
        assertTrue(o.renewMillis().size() >= 100, "renewals sent: " + o.renewMillis().size());
        assertTrue(o.max() <= MAX_RENEW_MILLIS, "slowest renewal " + o.max() + " ms, limit " + MAX_RENEW_MILLIS);
    }

    @Test
    void negativeControlWithThePhaseOneFenceRenewalsDoWaitForWrites() throws Exception {
        Outcome o = run(Duration.ofSeconds(8), true);

        System.out.println("RENEW-LOAD old-fence renewals=" + o.renewMillis().size() + " max=" + o.max() + "ms");
        assertTrue(o.max() > MAX_RENEW_MILLIS,
                "the control must show renewals waiting (max " + o.max() + " ms): otherwise the measurement cannot tell the fences apart");
    }

    private Outcome run(Duration duration, boolean oldFence) throws Exception {
        new ShardBootstrap(dataSource).bootstrap(1);
        var leases = new ShardLeaseRepository(dataSource, Duration.ofSeconds(30), Duration.ofSeconds(2));
        ShardLease lease = leases.acquire(0, "owner-a", null).orElseThrow();
        ShardContext shard = ShardContext.of(lease);
        var gate = new PausableDataSource(dataSource);
        gate.beforeEveryCommit(() -> sleep(HOLD_MS)); // hold the fence, with every lock the write took, for HOLD_MS
        var store = new HistoryStore(gate);
        var oldFenceLock = new ReentrantLock();

        ExecutorService pool = Executors.newFixedThreadPool(WRITERS + 1);
        AtomicBoolean stop = new AtomicBoolean();
        AtomicInteger committed = new AtomicInteger();
        List<Future<?>> writers = new ArrayList<>();
        for (int w = 0; w < WRITERS; w++) {
            int id = w;
            writers.add(pool.submit(() -> {
                int n = 0;
                while (!stop.get()) {
                    if (oldFence) {
                        holdOldFence(shard, oldFenceLock);
                        committed.incrementAndGet();
                    } else {
                        store.start(shard, new StartWorkflowRequest("w" + id + "-" + n++, "t", "q", TextNode.valueOf("x"), null, null),
                                UUID.randomUUID(), Instant.now());
                        committed.incrementAndGet();
                    }
                }
            }));
        }
        List<Long> millis = new ArrayList<>();
        int rejected = 0;
        try {
            while (committed.get() < 3) {
                Thread.sleep(10); // the load is on before the first renewal is measured
            }
            long end = System.nanoTime() + duration.toNanos();
            while (System.nanoTime() < end) {
                long sent = System.nanoTime();
                boolean ok = leases.renew(lease);
                millis.add((System.nanoTime() - sent) / 1_000_000);
                if (!ok) {
                    rejected++;
                }
                Thread.sleep(RENEW_EVERY_MS);
            }
        } finally {
            stop.set(true);
            for (Future<?> f : writers) {
                f.get(60, TimeUnit.SECONDS);
            }
            pool.shutdownNow();
        }
        return new Outcome(millis, rejected, committed.get());
    }

    /** The Phase 1 fence on raw JDBC: {@code FOR SHARE}, held for HOLD_MS, one at a time like the in-process lock. */
    private void holdOldFence(ShardContext shard, ReentrantLock inProcess) {
        inProcess.lock();
        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            c.createStatement().execute("SELECT range_id FROM shards WHERE shard_id = " + shard.shardId() + " FOR SHARE");
            sleep(HOLD_MS);
            c.commit();
        } catch (java.sql.SQLException e) {
            throw new RuntimeException(e);
        } finally {
            inProcess.unlock();
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
