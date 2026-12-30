package dev.dwe.server.shard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.server.DbTest;
import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.matching.MatchingService;
import dev.dwe.server.timer.TimerProcessor;
import java.time.Clock;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Which server owns which shard, and the fair-share rule that keeps one server from taking them all. */
class ShardManagerTest extends DbTest {

    private static final Duration TTL = Duration.ofSeconds(30);
    private static final long SECOND = 1_000_000_000L;

    @Autowired
    ShardLeaseRepository leases;

    @Autowired
    HistoryStore history;

    @Autowired
    MatchingService matching;

    @Autowired
    TimerProcessor timers;

    private final AtomicLong nanos = new AtomicLong();

    /** A manager with its background loops parked for an hour: the test drives {@code acquirePass} by hand. */
    private ShardManager server(int shardCount, int clusterSize) {
        return new ShardManager(new ShardBootstrap(dataSource), leases, history, matching, new TimerProcessor(Clock.systemUTC(), Duration.ofSeconds(1)),
                false, shardCount, clusterSize, TTL, Duration.ofHours(1), Duration.ofHours(1), false, Duration.ofSeconds(1), nanos::get);
    }

    private static Set<Integer> union(Set<Integer> a, Set<Integer> b) {
        Set<Integer> all = new HashSet<>(a);
        all.addAll(b);
        return all;
    }

    @Test
    void twoFreshServersSplitTheShards() {
        var a = server(4, 2);
        var b = server(4, 2);
        a.start();
        b.start();
        for (int i = 0; i < 4; i++) { // a few passes, each server greedy within its cap
            a.acquirePass();
            b.acquirePass();
        }

        assertEquals(2, a.ownedShardIds().size());
        assertEquals(2, b.ownedShardIds().size());
        assertEquals(Set.of(0, 1, 2, 3), union(a.ownedShardIds(), b.ownedShardIds()));
        a.stop();
        b.stop();
    }

    @Test
    void aFullRestartStillSplitsTheShards() {
        var first = server(4, 2);
        first.start();
        first.acquirePass(); // owns two, then everything dies; leases are still live
        first.stop();
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second'"); // ...and run out

        var a = server(4, 2);
        var b = server(4, 2);
        a.start();
        b.start();
        for (int i = 0; i < 4; i++) {
            a.acquirePass();
            b.acquirePass();
        }

        assertEquals(2, a.ownedShardIds().size(), "expired shards count against the cap, not only unowned ones");
        assertEquals(2, b.ownedShardIds().size());
        assertEquals(Set.of(0, 1, 2, 3), union(a.ownedShardIds(), b.ownedShardIds()));
        a.stop();
        b.stop();
    }

    @Test
    void aLoneServerEndsUpOwningEverything() {
        var lone = server(4, 2); // it was told to expect a peer that never comes
        lone.start();
        lone.acquirePass();
        assertEquals(2, lone.ownedShardIds().size(), "inside the window it leaves room for the peer");

        nanos.set(31 * SECOND);
        lone.acquirePass();

        assertEquals(Set.of(0, 1, 2, 3), lone.ownedShardIds());
        lone.stop();
    }

    @Test
    void aSurvivorAbsorbsADeadPeersShardsAfterItsWindow() {
        var a = server(4, 2);
        var b = server(4, 2);
        a.start();
        b.start();
        for (int i = 0; i < 4; i++) {
            a.acquirePass();
            b.acquirePass();
        }
        Set<Integer> aShards = a.ownedShardIds();
        // A dies: its leases run out and it renews nothing more
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE owner_id = ?", ownerOf(aShards.iterator().next()));

        b.acquirePass();
        assertEquals(2, b.ownedShardIds().size(), "inside its start-up window B still holds only its share");

        nanos.set(31 * SECOND);
        b.acquirePass();
        assertEquals(Set.of(0, 1, 2, 3), b.ownedShardIds(), "after the window nothing caps B");
        a.stop();
        b.stop();
    }

    @Test
    void aServerThatKnowsADifferentShardCountRefusesToStart() {
        server(4, 1).start();

        assertThrows(ShardCountMismatchException.class, () -> server(8, 1).start());
        assertThrows(ShardCountMismatchException.class, () -> server(2, 1).start());
    }

    @Test
    void shardForRoutesByWorkflowIdAndRefusesAShardItDoesNotOwn() {
        var router = new ShardRouter(4);
        var a = server(4, 2);
        a.start();
        a.acquirePass();
        String owned = null;
        String foreign = null;
        for (int i = 0; i < 100 && (owned == null || foreign == null); i++) {
            String id = "order-" + i;
            if (a.ownedShardIds().contains(router.shardOf(id))) {
                owned = id;
            } else {
                foreign = id;
            }
        }

        assertEquals(router.shardOf(owned), a.shardFor(owned).shardId());
        String stranger = foreign;
        var e = assertThrows(ShardNotOwnedException.class, () -> a.shardFor(stranger));
        assertEquals(router.shardOf(foreign), e.shardId());
        assertTrue(a.owns(router.shardOf(owned)));
        a.stop();
    }

    private String ownerOf(int shardId) {
        return jdbc.queryForObject("SELECT owner_id FROM shards WHERE shard_id = ?", String.class, shardId);
    }

    @Test
    void theRenewIntervalDefaultsToAThirdOfTheLeaseTtlSoShortLeasesStillRenewInTime() {
        assertEquals(Duration.ofSeconds(10), ShardManager.renewIntervalFor(null, Duration.ofSeconds(30)));
        assertEquals(Duration.ofSeconds(2), ShardManager.renewIntervalFor(null, Duration.ofSeconds(6)));
        assertEquals(Duration.ofMillis(250), ShardManager.renewIntervalFor(Duration.ofMillis(250), Duration.ofSeconds(30)));
    }

    /** A load that takes 20 s of (fake) time, as a shard with a large backlog might. */
    private final class SlowLoadMatching extends MatchingService {
        @Override
        public synchronized void loadShard(int shardId, java.util.Collection<dev.dwe.server.history.TransferTask> tasks) {
            nanos.addAndGet(20 * SECOND);
            super.loadShard(shardId, tasks);
        }
    }

    @Test
    void aSlowLoadDoesNotPushTheSelfFencePastTheLeaseExpiry() {
        var s = new ShardManager(new ShardBootstrap(dataSource), leases, history, new SlowLoadMatching(),
                new TimerProcessor(Clock.systemUTC(), Duration.ofSeconds(1)), false, 1, 1, TTL, Duration.ofHours(1),
                Duration.ofHours(1), true, Duration.ofSeconds(1), nanos::get);
        s.start(); // the acquire was sent at t=0; loading then took until t=20 s
        assertEquals(Set.of(0), s.ownedShardIds());

        nanos.set(24 * SECOND);
        s.checkSelfFenceNow();
        assertEquals(Set.of(0), s.ownedShardIds(), "inside the window");

        nanos.set(25 * SECOND);
        s.checkSelfFenceNow();

        assertEquals(Set.of(), s.ownedShardIds(),
                "the database extended the lease from t=0, so the fence is due at t=25 s, not 20 s later");
        s.stop();
    }
}
