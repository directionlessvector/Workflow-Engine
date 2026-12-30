package dev.dwe.server.shard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.server.DbTest;
import dev.dwe.server.shard.LeaseRenewer.LostLease;
import dev.dwe.server.shard.LeaseRenewer.Reason;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** The renewal loop and the self-fence. Time is a fake nanosecond counter; the database is real where it matters. */
class LeaseRenewerTest extends DbTest {

    private static final Duration TTL = Duration.ofSeconds(30);
    private static final long SECOND = 1_000_000_000L;

    private final AtomicLong now = new AtomicLong();
    private final List<LostLease> lost = new ArrayList<>();
    private final ShardLease lease = new ShardLease(0, 1, "owner-a");

    private LeaseRenewer renewer(LeaseRenewer.Renew renew, boolean selfFence) {
        return new LeaseRenewer(renew, TTL, Duration.ofSeconds(10), selfFence, now::get, lost::add);
    }

    @Test
    void renewalKeepsTheLeaseAliveAndRepeatedTicksMoveItForward() {
        new ShardBootstrap(dataSource).bootstrap(1);
        var leases = new ShardLeaseRepository(dataSource, TTL, Duration.ofSeconds(2));
        var owned = leases.acquire(0, "owner-a", null).orElseThrow();
        jdbc.update("UPDATE shards SET lease_expires_at = now() + interval '1 second' WHERE shard_id = 0");

        var renewer = renewer(leases::renew, true);
        renewer.track(owned, now.get());
        renewer.tick();

        Boolean extended = jdbc.queryForObject(
                "SELECT lease_expires_at > now() + interval '20 seconds' FROM shards WHERE shard_id = 0", Boolean.class);
        assertTrue(extended, "one tick must push the expiry out to about now + ttl");
        assertTrue(lost.isEmpty());
    }

    @Test
    void aRenewalRejectedBecauseAnotherOwnerHoldsTheShardReportsTheLossOnce() {
        new ShardBootstrap(dataSource).bootstrap(1);
        var leases = new ShardLeaseRepository(dataSource, TTL, Duration.ofSeconds(2));
        var owned = leases.acquire(0, "owner-a", null).orElseThrow();
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = 0");
        leases.acquire(0, "owner-b", null).orElseThrow();

        var renewer = renewer(leases::renew, true);
        renewer.track(owned, now.get());
        renewer.tick();
        renewer.tick();

        assertEquals(1, lost.size(), "the loss is reported once, then the shard is no longer tracked");
        assertEquals(Reason.RENEW_REJECTED, lost.get(0).reason());
        assertEquals(owned, lost.get(0).lease());
    }

    @Test
    void theSelfFenceTripsAtTtlMinusAScaledSixthAfterTheLastRenewal() {
        var renewer = renewer(l -> true, true);
        renewer.track(lease, now.get()); // the acquire counts as the first renewal, sent at t=0

        now.set(24 * SECOND);
        renewer.checkSelfFence();
        assertTrue(lost.isEmpty(), "at 24 s of a 30 s lease the owner may still write");

        now.set(25 * SECOND);
        renewer.checkSelfFence();
        assertEquals(1, lost.size());
        assertEquals(Reason.SELF_FENCE, lost.get(0).reason());

        renewer.checkSelfFence();
        assertEquals(1, lost.size(), "reported once");
    }

    @Test
    void theSelfFenceIsTimedFromWhenTheLastSuccessfulRenewWasSentNotWhenItReturned() {
        // A renewal that is sent at t=0 and returns at t=10 s: the database extended the lease from
        // about t=0, so the fence must trip at t=25 s, not at t=35 s.
        var renewer = renewer(l -> {
            now.set(10 * SECOND);
            return true;
        }, true);
        renewer.track(lease, now.get());
        now.set(0);
        renewer.tick();
        assertEquals(10 * SECOND, now.get());
        assertTrue(lost.isEmpty());

        now.set(24 * SECOND);
        renewer.checkSelfFence();
        assertTrue(lost.isEmpty());

        now.set(25 * SECOND);
        renewer.checkSelfFence();
        assertEquals(1, lost.size(), "timed from the send at t=0; timing it from the return at t=10 would wait until 35 s");
    }

    @Test
    void aRenewalThatThrowsIsNotALossButTheSelfFenceStillApplies() {
        var renewer = renewer(l -> {
            throw new RuntimeException("database unreachable");
        }, true);
        renewer.track(lease, now.get());

        now.set(10 * SECOND);
        renewer.tick();
        assertTrue(lost.isEmpty(), "an unreachable database does not prove the shard was taken");

        now.set(25 * SECOND);
        renewer.tick();
        assertEquals(1, lost.size());
        assertEquals(Reason.SELF_FENCE, lost.get(0).reason());
    }

    @Test
    void selfFenceCanBeDisabledForATest() {
        var renewer = renewer(l -> {
            throw new RuntimeException("database unreachable");
        }, false);
        renewer.track(lease, now.get());

        now.set(300 * SECOND);
        renewer.tick();
        renewer.checkSelfFence();

        assertTrue(lost.isEmpty());
    }

    @Test
    void aSuccessfulRenewalResetsTheSelfFenceClock() {
        var renewer = renewer(l -> true, true);
        renewer.track(lease, now.get());
        now.set(20 * SECOND);
        renewer.tick();
        now.set(40 * SECOND);
        renewer.checkSelfFence();
        assertTrue(lost.isEmpty(), "20 s since the last send is inside the window");
        assertFalse(renewer.isTracked(99));
    }

    @Test
    void theBackgroundLoopRenewsWithoutBeingTicked() throws Exception {
        new ShardBootstrap(dataSource).bootstrap(1);
        var leases = new ShardLeaseRepository(dataSource, Duration.ofSeconds(2), Duration.ofSeconds(2));
        var owned = leases.acquire(0, "owner-a", null).orElseThrow();
        var live = new LeaseRenewer(leases::renew, Duration.ofSeconds(2), Duration.ofMillis(100), true, System::nanoTime, lost::add);
        live.track(owned, System.nanoTime());
        live.start();
        try {
            Thread.sleep(3_500); // longer than the 2 s ttl: only renewals keep the lease
            assertTrue(leases.acquire(0, "owner-b", null).isEmpty(), "the lease must still be live");
            assertTrue(lost.isEmpty());
        } finally {
            live.stop();
        }
    }
}
