package dev.dwe.server.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.server.DbTest;
import dev.dwe.server.shard.ShardBootstrap;
import dev.dwe.server.shard.ShardContext;
import dev.dwe.server.shard.ShardLease;
import dev.dwe.server.shard.ShardLeaseRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * ADR-023. The fence is a {@code FOR KEY SHARE} lock and acquire takes {@code FOR UPDATE} first, so:
 * a lease renewal (a plain UPDATE, {@code FOR NO KEY UPDATE}) never waits for a write and never makes
 * one wait, while an acquire still waits for every in-flight write and every later fence waits for an
 * uncommitted acquire. Two or three real connections, no mocks.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class RenewNotBlockedByWriteTest extends DbTest {

    private final ExecutorService threads = Executors.newCachedThreadPool();
    private ShardLeaseRepository leases;
    private ShardLease ownerA;
    private ShardContext shardAtRangeOne;

    @BeforeEach
    void ownerAHoldsALiveLeaseAtRangeOne() {
        new ShardBootstrap(dataSource).bootstrap(1);
        leases = new ShardLeaseRepository(dataSource, Duration.ofSeconds(30), Duration.ofSeconds(30));
        ownerA = leases.acquire(0, "owner-a", null).orElseThrow();
        shardAtRangeOne = ShardContext.of(ownerA);
    }

    @AfterEach
    void stopThreads() {
        threads.shutdownNow();
    }

    private static StartWorkflowRequest request(String workflowId) {
        return new StartWorkflowRequest(workflowId, "placeOrder", "orders", TextNode.valueOf("in"), null, null);
    }

    private boolean aBackendIsWaitingOnALockFor(String queryFragment) {
        return jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock' AND query LIKE ?",
                Integer.class, "%" + queryFragment + "%") > 0;
    }

    private void awaitWaitingOn(String queryFragment) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!aBackendIsWaitingOnALockFor(queryFragment)) {
            if (System.nanoTime() > deadline) {
                fail("no backend ever waited on a lock for a statement containing: " + queryFragment);
            }
            Thread.sleep(25);
        }
    }

    @Test
    void renewDoesNotWaitForAnOpenWriteButAcquireStillDoes() throws Exception {
        var gate = new PausableDataSource(dataSource);
        var pause = gate.pauseNextCommit();
        // A write that has taken the fence and everything else, and stops just before commit.
        CompletableFuture<StartResult> write = CompletableFuture.supplyAsync(() -> {
            try {
                return new HistoryStore(gate).start(shardAtRangeOne, request("order-1"), UUID.randomUUID(), Instant.now());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, threads);
        pause.awaitReached();
        try {
            CompletableFuture<Boolean> renew = CompletableFuture.supplyAsync(() -> leases.renew(ownerA), threads);
            try {
                assertTrue(renew.get(2, TimeUnit.SECONDS), "renew succeeds");
            } catch (TimeoutException blocked) {
                fail("renew was blocked by a write that holds the fence");
            }

            // The lease is expired again; now an acquire must wait for the open write.
            jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = 0");
            CompletableFuture<?> acquire = CompletableFuture.supplyAsync(
                    () -> leases.acquire(0, "owner-b", null, Duration.ofSeconds(30)), threads);
            awaitWaitingOn("FOR UPDATE");
            assertEquals(false, acquire.isDone(), "acquire waits for the write");
            pause.release();
            write.get(10, TimeUnit.SECONDS);
            acquire.get(10, TimeUnit.SECONDS);
        } finally {
            pause.release();
        }
        assertEquals(2, jdbc.queryForObject("SELECT range_id FROM shards WHERE shard_id = 0", Long.class));
    }

    /** A fence that starts while an acquire is open must wait for it and then see the new range_id. */
    @Test
    void aFenceArrivingWhileAcquireIsUncommittedBlocksAndReadsTheNewRangeId() throws Exception {
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = 0");
        var gate = new PausableDataSource(dataSource);
        var pause = gate.pauseNextCommit();
        var acquiringLeases = new ShardLeaseRepository(gate, Duration.ofSeconds(30), Duration.ofSeconds(30));
        CompletableFuture<?> acquire = CompletableFuture.supplyAsync(
                () -> acquiringLeases.acquire(0, "owner-b", null), threads);
        pause.awaitReached(); // B has updated range_id to 2 and has not committed

        // A's write begins now, at range 1. Its fence must not slip past B's open acquire.
        CompletableFuture<StartResult> write = CompletableFuture.supplyAsync(() -> {
            try {
                return new HistoryStore(dataSource).start(shardAtRangeOne, request("order-1"), UUID.randomUUID(), Instant.now());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, threads);
        try {
            awaitWaitingOn("SELECT range_id FROM shards");
        } finally {
            pause.release();
        }
        acquire.get(10, TimeUnit.SECONDS);

        ExecutionException failure = org.junit.jupiter.api.Assertions.assertThrows(
                ExecutionException.class, () -> write.get(10, TimeUnit.SECONDS));
        assertTrue(failure.getCause().getCause() instanceof FencedException, String.valueOf(failure.getCause()));
        assertTrue(failure.getCause().getMessage().contains("current range_id=2"), failure.getCause().getMessage());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM workflow_executions", Integer.class), "nothing was written");
    }

    /** A standby polling for a shard that is leased must not queue behind writers or take a lock. */
    @Test
    void anAcquireAgainstALiveLeaseReturnsAtOnceWhileAWriteIsOpen() throws Exception {
        var gate = new PausableDataSource(dataSource);
        var pause = gate.pauseNextCommit();
        CompletableFuture<StartResult> write = CompletableFuture.supplyAsync(() -> {
            try {
                return new HistoryStore(gate).start(shardAtRangeOne, request("order-1"), UUID.randomUUID(), Instant.now());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, threads);
        pause.awaitReached();
        try {
            CompletableFuture<?> standby = CompletableFuture.supplyAsync(() -> leases.acquire(0, "owner-b", null), threads);
            try {
                assertTrue(standby.get(2, TimeUnit.SECONDS).equals(java.util.Optional.empty()), "the lease is live: nothing to take");
            } catch (TimeoutException waited) {
                fail("an acquire that cannot succeed waited for a write");
            }
        } finally {
            pause.release();
        }
        write.get(10, TimeUnit.SECONDS);
    }
}
