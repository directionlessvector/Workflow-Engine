package dev.dwe.server.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.server.DbTest;
import dev.dwe.server.shard.ShardBootstrap;
import dev.dwe.server.shard.ShardContext;
import dev.dwe.server.shard.ShardLeaseRepository;
import java.sql.Connection;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Exit criterion 4: writes to one shard commit in task_id order. The hook is the commit of a
 * {@link PausableDataSource}, which runs after every id of the write has been allocated.
 */
class TaskIdOrderTest extends DbTest {

    private final ExecutorService threads = Executors.newCachedThreadPool();
    private ShardContext shard;

    @BeforeEach
    void ownShardZero() {
        new ShardBootstrap(dataSource).bootstrap(1);
        var leases = new ShardLeaseRepository(dataSource, Duration.ofSeconds(30), Duration.ofSeconds(2));
        shard = ShardContext.of(leases.acquire(0, "owner-a", null).orElseThrow());
    }

    @AfterEach
    void stopThreads() {
        threads.shutdownNow();
    }

    private static StartWorkflowRequest request(String workflowId) {
        return new StartWorkflowRequest(workflowId, "placeOrder", "orders", TextNode.valueOf("in"), null, null);
    }

    private CompletableFuture<StartResult> startAsync(HistoryStore store, String workflowId) {
        return CompletableFuture.supplyAsync(
                () -> store.start(shard, request(workflowId), UUID.randomUUID(), Instant.now()), threads);
    }

    private long taskIdOf(String workflowId) {
        return jdbc.queryForObject("SELECT task_id FROM transfer_tasks WHERE workflow_id = ?", Long.class, workflowId);
    }

    @Test
    void aSecondWriterWaitsForTheFirstToCommitSoItsTaskIdIsHigher() throws Exception {
        var gate = new PausableDataSource(dataSource);
        var store = new HistoryStore(gate);
        var pause = gate.pauseNextCommit();

        // W1 allocates its id and stops before commit.
        CompletableFuture<StartResult> w1 = startAsync(store, "order-1");
        pause.awaitReached();
        assertEquals(1, shard.taskIds().issued());

        // W2 starts. It must queue on the shard lock, not allocate.
        CompletableFuture<StartResult> w2 = startAsync(store, "order-2");
        var snapshots = observeTransferTasks();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!shard.writeLock().hasQueuedThreads() && !w2.isDone() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        try {
            assertTrue(shard.writeLock().hasQueuedThreads(),
                    "W2 did not wait on the shard lock: it allocated an id and went ahead of W1");
            assertEquals(1, shard.taskIds().issued(), "W2 allocated an id while W1 was still uncommitted");
            assertFalse(w2.isDone());
        } finally {
            pause.release();
        }

        w1.get(10, TimeUnit.SECONDS);
        w2.get(10, TimeUnit.SECONDS);
        snapshots.stop();
        assertTrue(taskIdOf("order-1") < taskIdOf("order-2"));
        assertFalse(snapshots.sawGap.get(), "a snapshot showed W2's task without W1's");
    }

    @Test
    void fiftyConcurrentWritersAlwaysShowAContiguousRunOfTaskIds() throws Exception {
        var gate = new PausableDataSource(dataSource);
        gate.beforeEveryCommit(() -> {
            try {
                Thread.sleep(ThreadLocalRandom.current().nextInt(0, 15));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        var store = new HistoryStore(gate);
        var snapshots = observeTransferTasks();

        List<CompletableFuture<StartResult>> writers = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            writers.add(startAsync(store, "order-" + i));
        }
        for (var w : writers) {
            w.get(60, TimeUnit.SECONDS);
        }
        snapshots.stop();

        assertEquals(50, jdbc.queryForObject("SELECT count(*) FROM transfer_tasks", Integer.class));
        assertFalse(snapshots.sawGap.get(), "a snapshot showed a task id while a lower one was invisible");
        assertTrue(snapshots.taken.get() > 5, "the poller took too few snapshots to prove anything");
    }

    /** Polls from a connection outside the pool; flags any snapshot whose ids are not 0..n-1 of the range. */
    private Snapshots observeTransferTasks() {
        var s = new Snapshots();
        long base = shard.rangeId() << 24;
        s.thread = new Thread(() -> {
            try (Connection c = directConnection()) {
                while (s.running.get()) {
                    List<Long> ids = new ArrayList<>();
                    try (var rs = c.createStatement().executeQuery("SELECT task_id FROM transfer_tasks ORDER BY task_id")) {
                        while (rs.next()) {
                            ids.add(rs.getLong(1));
                        }
                    }
                    for (int i = 0; i < ids.size(); i++) {
                        if (ids.get(i) != base + i) {
                            s.sawGap.set(true);
                        }
                    }
                    s.taken.incrementAndGet();
                }
            } catch (Exception e) {
                s.failure.set(e);
            }
        });
        s.thread.start();
        return s;
    }

    private static final class Snapshots {
        final AtomicBoolean running = new AtomicBoolean(true);
        final AtomicBoolean sawGap = new AtomicBoolean();
        final java.util.concurrent.atomic.AtomicInteger taken = new java.util.concurrent.atomic.AtomicInteger();
        final AtomicReference<Exception> failure = new AtomicReference<>();
        Thread thread;

        void stop() throws Exception {
            running.set(false);
            thread.join(5000);
            if (failure.get() != null) {
                throw failure.get();
            }
        }
    }
}
