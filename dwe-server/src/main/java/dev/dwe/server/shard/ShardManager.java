package dev.dwe.server.shard;

import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.matching.MatchingService;
import dev.dwe.server.shard.LeaseRenewer.LostLease;
import dev.dwe.server.timer.TimerProcessor;
import java.time.Duration;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Owns the set of shards this server holds: acquires them, keeps their leases renewed, and answers
 * which {@link ShardContext} a workflow id belongs to (ADR-022).
 *
 * <p><b>Fair share.</b> For one lease TTL after {@link #start}, a server holds at most
 * {@code ceil(shardCount / clusterSize)} shards, counting both unowned and expired ones, so that
 * servers starting together, including all of them after a full restart, split the shards instead of
 * the quickest taking all. After the window there is no cap: a lone survivor absorbs everything. There
 * is no rebalancing: a server that comes back later gets only what is free.
 */
@Component
public class ShardManager {

    private static final Logger log = LoggerFactory.getLogger(ShardManager.class);

    private final ShardBootstrap bootstrap;
    private final ShardLeaseRepository leases;
    private final HistoryStore history;
    private final MatchingService matching;
    private final TimerProcessor timers;
    private final boolean runDispatcher;
    private final ShardRouter router;
    private final int clusterSize;
    private final long windowNanos;
    private final Duration acquireInterval;
    private final Duration acquireGiveUp;
    private final LongSupplier nanos;
    private final LeaseRenewer renewer;

    private final ConcurrentHashMap<Integer, ShardContext> owned = new ConcurrentHashMap<>();
    private volatile String ownerId;
    private volatile long startedAtNanos;
    private ScheduledExecutorService acquirer;

    @Autowired
    public ShardManager(
            ShardBootstrap bootstrap,
            ShardLeaseRepository leases,
            HistoryStore history,
            MatchingService matching,
            TimerProcessor timers,
            @Value("${dwe.timer.dispatcher:true}") boolean runDispatcher,
            @Value("${dwe.shard.count:1}") int shardCount,
            @Value("${dwe.cluster.size:1}") int clusterSize,
            @Value("${dwe.shard.lease-ttl:30s}") Duration leaseTtl,
            @Value("${dwe.shard.renew-interval:10s}") Duration renewInterval,
            @Value("${dwe.shard.acquire-interval:1s}") Duration acquireInterval,
            @Value("${dwe.shard.self-fence:true}") boolean selfFence,
            @Value("${dwe.shard.acquire-give-up:60s}") Duration acquireGiveUp) {
        this(bootstrap, leases, history, matching, timers, runDispatcher, shardCount, clusterSize, leaseTtl,
                renewInterval, acquireInterval, selfFence, acquireGiveUp, System::nanoTime);
    }

    /** For tests: the clock is injectable so the start-up window can be crossed without waiting. */
    public ShardManager(
            ShardBootstrap bootstrap,
            ShardLeaseRepository leases,
            HistoryStore history,
            MatchingService matching,
            TimerProcessor timers,
            boolean runDispatcher,
            int shardCount,
            int clusterSize,
            Duration leaseTtl,
            Duration renewInterval,
            Duration acquireInterval,
            boolean selfFence,
            Duration acquireGiveUp,
            LongSupplier nanos) {
        this.bootstrap = bootstrap;
        this.leases = leases;
        this.history = history;
        this.matching = matching;
        this.timers = timers;
        this.runDispatcher = runDispatcher;
        this.router = new ShardRouter(shardCount);
        this.clusterSize = Math.max(1, clusterSize);
        this.windowNanos = leaseTtl.toNanos();
        this.acquireInterval = acquireInterval;
        this.acquireGiveUp = acquireGiveUp;
        this.nanos = nanos;
        this.renewer = new LeaseRenewer(leases::renew, leaseTtl, renewInterval, selfFence, nanos, this::onLost);
    }

    /**
     * Creates the shard rows, takes the shards this server may take now, and starts the renewal and
     * acquire loops. A lone server (cluster size 1) waits out a dead predecessor's lease before
     * returning; in a cluster a server may legitimately hold nothing yet, so it returns after one pass.
     * Calling it again is a restart: everything held before is forgotten.
     *
     * @throws ShardCountMismatchException the database was created with another shard count
     */
    public void start() {
        stop();
        bootstrap.bootstrap(router.shardCount());
        ownerId = "server-" + UUID.randomUUID();
        startedAtNanos = nanos.getAsLong();
        long deadline = System.nanoTime() + acquireGiveUp.toNanos();
        acquirePass();
        while (clusterSize == 1 && owned.isEmpty() && System.nanoTime() < deadline) {
            sleep(250);
            acquirePass();
        }
        if (owned.isEmpty()) {
            log.warn("server {} holds no shard yet; it keeps polling", ownerId);
        }
        if (runDispatcher) {
            timers.start();
        }
        renewer.start();
        synchronized (this) {
            acquirer = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "shard-acquirer");
                t.setDaemon(true);
                return t;
            });
            acquirer.scheduleWithFixedDelay(this::safePass, acquireInterval.toMillis(), acquireInterval.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    /** Stops the loops and forgets every shard. The leases are left to expire; nothing is released. */
    public void stop() {
        renewer.stop();
        synchronized (this) {
            if (acquirer != null) {
                acquirer.shutdownNow();
                acquirer = null;
            }
        }
        for (ShardContext s : owned.values()) {
            renewer.untrack(s.shardId());
        }
        owned.clear();
    }

    /** One scan over the shards this server does not hold; takes those the fair-share rule allows. */
    public synchronized void acquirePass() {
        String owner = ownerId;
        if (owner == null) {
            return;
        }
        int cap = Integer.MAX_VALUE;
        if (nanos.getAsLong() - startedAtNanos < windowNanos) {
            cap = (router.shardCount() + clusterSize - 1) / clusterSize;
        }
        for (int shardId = 0; shardId < router.shardCount(); shardId++) {
            if (owned.size() >= cap) {
                return;
            }
            if (owned.containsKey(shardId)) {
                continue;
            }
            try {
                var acquired = leases.acquire(shardId, owner, null);
                if (acquired.isPresent()) {
                    adopt(acquired.get());
                }
            } catch (LeaseBusyException busy) {
                // an in-flight write held the shard row past lock_timeout: the next pass tries again
            } catch (RuntimeException e) {
                log.warn("acquiring shard_id={} failed: {}", shardId, e.toString());
            }
        }
    }

    private void adopt(ShardLease lease) {
        ShardContext context = ShardContext.of(lease);
        matching.loadShard(lease.shardId(), history.loadTransferTasks(lease.shardId()));
        timers.loadShard(lease.shardId(), history.loadTimers(lease.shardId()));
        owned.put(lease.shardId(), context);
        renewer.track(lease);
        log.info("shard acquired shard_id={} range_id={} owner={}", lease.shardId(), lease.rangeId(), lease.ownerId());
    }

    private void onLost(LostLease lost) {
        // Relinquishing is checkpoint A4; until then only the bookkeeping that must not be skipped.
        owned.computeIfPresent(lost.lease().shardId(), (id, c) -> c.rangeId() == lost.lease().rangeId() ? null : c);
    }

    private void safePass() {
        try {
            acquirePass();
        } catch (Throwable t) {
            log.error("shard acquire pass failed", t);
        }
    }

    /**
     * The shard a workflow id lives on.
     *
     * @throws ShardNotOwnedException this server does not hold it
     */
    public ShardContext shardFor(String workflowId) {
        int shardId = router.shardOf(workflowId);
        ShardContext s = owned.get(shardId);
        if (s == null || s.lost().get()) {
            throw new ShardNotOwnedException(shardId);
        }
        return s;
    }

    public boolean owns(int shardId) {
        ShardContext s = owned.get(shardId);
        return s != null && !s.lost().get();
    }

    public Set<Integer> ownedShardIds() {
        return new TreeSet<>(owned.keySet());
    }

    public int shardCount() {
        return router.shardCount();
    }

    @jakarta.annotation.PreDestroy
    void shutdown() {
        stop();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while waiting for a shard", e);
        }
    }
}
