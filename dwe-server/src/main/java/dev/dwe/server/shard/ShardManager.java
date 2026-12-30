package dev.dwe.server.shard;

import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.matching.MatchingService;
import dev.dwe.server.shard.LeaseRenewer.LostLease;
import dev.dwe.server.timer.TimerProcessor;
import java.time.Duration;
import java.util.Set;
import java.util.TreeSet;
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
    private final boolean background;
    private final dev.dwe.server.config.IdSource ids;
    private final ShardRouter router;
    private final int clusterSize;
    private final long windowNanos;
    private final Duration acquireInterval;
    private final Duration acquireGiveUp;
    private final LongSupplier nanos;
    private final LeaseRenewer renewer;
    private final java.util.function.Supplier<String> address;

    private final ConcurrentHashMap<Integer, ShardContext> owned = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, ShardReload> reloads = new ConcurrentHashMap<>();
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
            @Value("${dwe.shard.renew-interval:#{null}}") Duration renewInterval,
            @Value("${dwe.shard.acquire-interval:1s}") Duration acquireInterval,
            @Value("${dwe.shard.self-fence:true}") boolean selfFence,
            @Value("${dwe.shard.acquire-give-up:60s}") Duration acquireGiveUp,
            @Value("${dwe.shard.fair-share-window:#{null}}") Duration fairShareWindow,
            @Value("${dwe.shard.background:true}") boolean background,
            dev.dwe.server.config.IdSource ids,
            dev.dwe.server.config.Ticker ticker,
            org.springframework.core.env.Environment env) {
        this(bootstrap, leases, history, matching, timers, runDispatcher, shardCount, clusterSize, leaseTtl,
                renewIntervalFor(renewInterval, leaseTtl), acquireInterval, selfFence, acquireGiveUp, ticker::nanos,
                fairShareWindow != null ? fairShareWindow : leaseTtl, () -> addressFrom(env), background, ids);
    }

    /** {@code dwe.server.address}, else this server's own port on localhost (known once the web server is up). */
    private static String addressFrom(org.springframework.core.env.Environment env) {
        String configured = env.getProperty("dwe.server.address");
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        String port = env.getProperty("local.server.port");
        return port == null ? null : "http://localhost:" + port;
    }

    /** Unset means a third of the TTL: three tries before the self-fence at five sixths. */
    static Duration renewIntervalFor(Duration configured, Duration leaseTtl) {
        return configured != null ? configured : leaseTtl.dividedBy(3);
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
        this(bootstrap, leases, history, matching, timers, runDispatcher, shardCount, clusterSize, leaseTtl, renewInterval,
                acquireInterval, selfFence, acquireGiveUp, nanos, leaseTtl, () -> null);
    }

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
            LongSupplier nanos,
            Duration fairShareWindow,
            java.util.function.Supplier<String> address) {
        this(bootstrap, leases, history, matching, timers, runDispatcher, shardCount, clusterSize, leaseTtl, renewInterval,
                acquireInterval, selfFence, acquireGiveUp, nanos, fairShareWindow, address, true,
                dev.dwe.server.config.IdSource.random());
    }

    /**
     * {@code background=false} (ADR-028) starts no renewer, watchdog, acquirer or timer dispatcher: the caller
     * drives {@link #acquirePass}, {@link #renewNow} and {@link #checkSelfFenceNow} itself. The first acquire
     * pass in {@link #start} still runs.
     */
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
            LongSupplier nanos,
            Duration fairShareWindow,
            java.util.function.Supplier<String> address,
            boolean background,
            dev.dwe.server.config.IdSource ids) {
        this.background = background;
        this.ids = ids;
        this.address = address;
        this.bootstrap = bootstrap;
        this.leases = leases;
        this.history = history;
        this.matching = matching;
        this.timers = timers;
        this.runDispatcher = runDispatcher;
        this.router = new ShardRouter(shardCount);
        this.clusterSize = Math.max(1, clusterSize);
        this.windowNanos = fairShareWindow.toNanos();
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
        history.onFenced(this::onFenced);
        bootstrap.bootstrap(router.shardCount());
        ownerId = "server-" + ids.next();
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
        if (!background) {
            return;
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
                long sent = nanos.getAsLong(); // before the acquire: the lease runs from the database's transaction start
                var acquired = leases.acquire(shardId, owner, null, address.get());
                if (acquired.isPresent()) {
                    adopt(acquired.get(), sent);
                }
            } catch (LeaseBusyException busy) {
                // an in-flight write held the shard row past lock_timeout: the next pass tries again
            } catch (RuntimeException e) {
                log.warn("acquiring shard_id={} failed: {}", shardId, e.toString());
            }
        }
    }

    /**
     * From the moment the lease is ours to the moment the shard is published as serving: load the outbox rows and the
     * timers, rebuild matching and the timer heap, swap the context in. Timed with {@code System.nanoTime} (not the
     * injectable lease clock) and logged as {@code shard_reload_ms}, so a real failover log carries the same figure
     * the benchmark measures. Excludes failure detection and the lease wait.
     */
    private void adopt(ShardLease lease, long sentNanos) {
        int shardId = lease.shardId();
        long begin = System.nanoTime();
        ShardContext context = ShardContext.of(lease);
        var transfer = history.loadTransferTasks(shardId);
        long afterTransfer = System.nanoTime();
        var timerRows = history.loadTimers(shardId);
        long afterTimers = System.nanoTime();
        matching.loadShard(shardId, transfer);
        timers.loadShard(shardId, timerRows);
        owned.put(shardId, context);
        renewer.track(lease, sentNanos);
        long end = System.nanoTime();
        ShardReload reload = new ShardReload(shardId, lease.rangeId(), afterTransfer - begin, afterTimers - afterTransfer,
                end - afterTimers, end - begin);
        reloads.put(shardId, reload);
        log.info("shard acquired shard_id={} range_id={} owner={} shard_reload_ms={} transfer_rows={} timer_rows={}"
                + " transfer_load_ms={} timer_load_ms={} reset_ms={}", shardId, lease.rangeId(), lease.ownerId(),
                reload.totalNanos() / 1e6, transfer.size(), timerRows.size(),
                reload.transferLoadNanos() / 1e6, reload.timerLoadNanos() / 1e6, reload.resetNanos() / 1e6);
    }

    private void onLost(LostLease lost) {
        ShardContext c = owned.get(lost.lease().shardId());
        if (c != null && c.rangeId() == lost.lease().rangeId()) { // not a stale report about an earlier tenure
            relinquish(c, lost.reason().name());
        }
    }

    private void onFenced(ShardContext fenced) {
        if (owned.get(fenced.shardId()) == fenced) {
            relinquish(fenced, "FENCED");
        }
    }

    /** Stop treating a shard as ours (ADR-025). Idempotent. Serves everything else as before. */
    public void relinquish(int shardId, String reason) {
        ShardContext c = owned.get(shardId);
        if (c != null) {
            relinquish(c, reason);
        }
    }

    /**
     * Order matters: mark first, so new writes are refused at once; then forget the in-memory work
     * (queued tasks, timers) so nothing is handed out or fired for a shard another server now owns.
     * A write already past its fence is not interrupted: it commits, because its owner held the shard.
     * The lease is not released; it simply stops being renewed.
     */
    private void relinquish(ShardContext c, String reason) {
        if (!c.lost().compareAndSet(false, true)) {
            return;
        }
        log.warn("shard relinquished shard_id={} range_id={} reason={}", c.shardId(), c.rangeId(), reason);
        renewer.untrack(c.shardId());
        matching.dropShard(c.shardId());
        timers.dropShard(c.shardId());
        owned.remove(c.shardId(), c);
    }

    /** One renewal pass now. For tests; the background loop does the same on a timer. */
    public void renewNow() {
        renewer.tick();
    }

    /** One self-fence check now. For tests; the background loop does the same on a timer. */
    public void checkSelfFenceNow() {
        renewer.checkSelfFence();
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

    /** The shard a workflow id lives on, whether or not this server owns it. */
    public int shardIdOf(String workflowId) {
        return router.shardOf(workflowId);
    }

    /** Where this server publishes that it can be reached, or null when it has not been told. */
    public String address() {
        return address.get();
    }

    public boolean owns(int shardId) {
        ShardContext s = owned.get(shardId);
        return s != null && !s.lost().get();
    }

    public Set<Integer> ownedShardIds() {
        return new TreeSet<>(owned.keySet());
    }

    /** The timing of the most recent reload of a shard this server acquired, or null. */
    public ShardReload lastReload(int shardId) {
        return reloads.get(shardId);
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
