package dev.dwe.server.shard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.server.DbTest;
import java.sql.Connection;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ShardLeaseTest extends DbTest {

    private ShardLeaseRepository leases;

    @BeforeEach
    void bootstrapOneShard() {
        new ShardBootstrap(dataSource).bootstrap(1);
        leases = new ShardLeaseRepository(dataSource, Duration.ofSeconds(30), Duration.ofSeconds(2));
    }

    private void expireLease() {
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = 0");
    }

    private long rangeId() {
        return jdbc.queryForObject("SELECT range_id FROM shards WHERE shard_id = 0", Long.class);
    }

    @Test
    void aFreshShardIsAcquiredAtRangeOne() {
        ShardLease lease = leases.acquire(0, "owner-a", null).orElseThrow();
        assertEquals(new ShardLease(0, 1, "owner-a"), lease);
    }

    @Test
    void acquireRecordsTheOwnersAddressAndTheNextOwnerReplacesIt() {
        leases.acquire(0, "owner-a", null, "http://a:8080", Duration.ofSeconds(2)).orElseThrow();
        assertEquals("http://a:8080", jdbc.queryForObject("SELECT owner_address FROM shards WHERE shard_id = 0", String.class));

        expireLease();
        leases.acquire(0, "owner-b", null, "http://b:8080", Duration.ofSeconds(2)).orElseThrow();
        assertEquals("http://b:8080", jdbc.queryForObject("SELECT owner_address FROM shards WHERE shard_id = 0", String.class));

        expireLease();
        leases.acquire(0, "owner-c", null).orElseThrow(); // an owner that has no address does not inherit the last one
        assertNull(jdbc.queryForObject("SELECT owner_address FROM shards WHERE shard_id = 0", String.class));
    }

    @Test
    void aLiveLeaseCannotBeTakenByAnotherOwner() {
        leases.acquire(0, "owner-a", null).orElseThrow();

        assertEquals(Optional.empty(), leases.acquire(0, "owner-b", null));
        assertEquals(1, rangeId());
    }

    @Test
    void anExpiredLeaseIsTakenOverWithAHigherRangeId() {
        leases.acquire(0, "owner-a", null).orElseThrow();
        expireLease();

        ShardLease lease = leases.acquire(0, "owner-b", null).orElseThrow();

        assertEquals(new ShardLease(0, 2, "owner-b"), lease);
    }

    @Test
    void theOwnerRollsItsOwnRangeOverWhileTheLeaseIsLive() {
        ShardLease first = leases.acquire(0, "owner-a", null).orElseThrow();

        ShardLease second = leases.acquire(0, "owner-a", first.rangeId()).orElseThrow();

        assertEquals(2, second.rangeId());
    }

    @Test
    void aRolloverWithAStaleRangeIdIsRefused() {
        ShardLease first = leases.acquire(0, "owner-a", null).orElseThrow();
        leases.acquire(0, "owner-a", first.rangeId()).orElseThrow();

        assertEquals(Optional.empty(), leases.acquire(0, "owner-a", first.rangeId()));
        assertEquals(2, rangeId());
    }

    @Test
    void renewExtendsTheLeaseAndNothingElse() {
        ShardLease lease = leases.acquire(0, "owner-a", null).orElseThrow();
        jdbc.update("UPDATE shards SET lease_expires_at = now() + interval '1 second' WHERE shard_id = 0");

        assertTrue(leases.renew(lease));

        assertTrue(jdbc.queryForObject(
                "SELECT lease_expires_at > now() + interval '20 seconds' FROM shards WHERE shard_id = 0", Boolean.class));
        assertEquals(1, rangeId());
        assertEquals("owner-a", jdbc.queryForObject("SELECT owner_id FROM shards WHERE shard_id = 0", String.class));
    }

    @Test
    void renewByAnOwnerThatLostTheShardFails() {
        ShardLease stale = leases.acquire(0, "owner-a", null).orElseThrow();
        expireLease();
        leases.acquire(0, "owner-b", null).orElseThrow();

        assertFalse(leases.renew(stale));
    }

    @Test
    void renewStillWorksAfterExpiryWhenNobodyAcquiredInBetween() {
        ShardLease lease = leases.acquire(0, "owner-a", null).orElseThrow();
        expireLease();

        assertTrue(leases.renew(lease));
        assertEquals(1, rangeId());
    }

    @Test
    void acquireGivesUpAfterTheLockTimeoutWhileAWriteHoldsTheShardLock() throws Exception {
        leases.acquire(0, "owner-a", null).orElseThrow();
        expireLease();
        try (Connection write = dataSource.getConnection()) {
            write.setAutoCommit(false);
            write.createStatement().execute("SELECT range_id FROM shards WHERE shard_id = 0 FOR SHARE");

            long start = System.nanoTime();
            assertThrows(
                    LeaseBusyException.class,
                    () -> leases.acquire(0, "owner-b", null, Duration.ofMillis(300)));
            long waitedMillis = (System.nanoTime() - start) / 1_000_000;

            assertTrue(waitedMillis >= 250, "it must wait for the lock before giving up: " + waitedMillis + "ms");
            write.rollback();
        }
        assertEquals(1, rangeId(), "a timed-out acquire changes nothing");
    }
}
