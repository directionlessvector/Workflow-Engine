package dev.dwe.server.shard;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Renews the leases a server holds and stops it writing before they can have expired (ADR-025).
 *
 * <p>Two loops on two threads, because the self-fence must not wait for a renewal that is stuck:
 * the renewal loop calls the database every {@code interval}; the watchdog checks the clocks every
 * {@code checkEvery}. A shard is lost when a renewal is rejected (another owner holds it), or when
 * {@code ttl - ttl/6} has passed since the last successful renewal was <em>sent</em>.
 * The sent time is the right origin: the database extends the lease from when it ran the UPDATE,
 * which is between the send and the return, so timing from the return could outlive the lease.
 * An unreachable database is not a loss (nothing says the shard was taken) but the self-fence
 * still applies, which is what stops a partitioned owner from writing on a lease it cannot renew.
 */
public final class LeaseRenewer {

    private static final Logger log = LoggerFactory.getLogger(LeaseRenewer.class);

    public enum Reason {
        RENEW_REJECTED,
        SELF_FENCE
    }

    public record LostLease(ShardLease lease, Reason reason) {}

    @FunctionalInterface
    public interface Renew {
        boolean renew(ShardLease lease);
    }

    private record Tracked(ShardLease lease, long lastSentNanos) {}

    private final Renew renew;
    private final long selfFenceAfterNanos;
    private final Duration interval;
    private final Duration checkEvery;
    private final boolean selfFence;
    private final LongSupplier nanos;
    private final Consumer<LostLease> onLost;
    private final Map<Integer, Tracked> tracked = new ConcurrentHashMap<>();
    private ScheduledExecutorService scheduler;

    public LeaseRenewer(
            Renew renew,
            Duration ttl,
            Duration interval,
            boolean selfFence,
            LongSupplier nanos,
            Consumer<LostLease> onLost) {
        this.renew = renew;
        this.selfFenceAfterNanos = ttl.toNanos() - ttl.toNanos() / 6;
        this.interval = interval;
        this.checkEvery = Duration.ofMillis(Math.max(10, Math.min(250, ttl.toMillis() / 60)));
        this.selfFence = selfFence;
        this.nanos = nanos;
        this.onLost = onLost;
    }

    /**
     * Start renewing a lease just acquired. {@code sentNanos} is the clock reading taken <em>before</em> the
     * acquire was issued, not when this is called: the database's {@code now()} is the transaction start, so the
     * lease runs from about then, and whatever the caller did in between (loading tasks and timers) must not
     * push the self-fence past the expiry.
     */
    public void track(ShardLease lease, long sentNanos) {
        tracked.put(lease.shardId(), new Tracked(lease, sentNanos));
    }

    public void untrack(int shardId) {
        tracked.remove(shardId);
    }

    public boolean isTracked(int shardId) {
        return tracked.containsKey(shardId);
    }

    /** One renewal pass over every tracked lease. */
    public void tick() {
        for (Tracked t : tracked.values()) {
            long sent = nanos.getAsLong();
            try {
                if (renew.renew(t.lease())) {
                    tracked.replace(t.lease().shardId(), t, new Tracked(t.lease(), sent));
                } else {
                    lose(t, Reason.RENEW_REJECTED);
                }
            } catch (RuntimeException e) {
                log.warn("renewal failed shard_id={} range_id={}: {}", t.lease().shardId(), t.lease().rangeId(), e.toString());
            }
        }
        checkSelfFence();
    }

    /** Lose every lease that has gone {@code ttl - ttl/6} without a successful renewal. */
    public void checkSelfFence() {
        if (!selfFence) {
            return;
        }
        long now = nanos.getAsLong();
        for (Tracked t : tracked.values()) {
            if (now - t.lastSentNanos() >= selfFenceAfterNanos) {
                lose(t, Reason.SELF_FENCE);
            }
        }
    }

    private void lose(Tracked t, Reason reason) {
        if (tracked.remove(t.lease().shardId(), t)) {
            log.warn("shard lost shard_id={} range_id={} reason={}", t.lease().shardId(), t.lease().rangeId(), reason);
            onLost.accept(new LostLease(t.lease(), reason));
        }
    }

    public synchronized void start() {
        if (scheduler != null) {
            return;
        }
        scheduler = Executors.newScheduledThreadPool(2, r -> {
            Thread th = new Thread(r, "lease-renewer");
            th.setDaemon(true);
            return th;
        });
        scheduler.scheduleWithFixedDelay(this::safeTick, interval.toMillis(), interval.toMillis(), TimeUnit.MILLISECONDS);
        scheduler.scheduleWithFixedDelay(this::safeCheck, checkEvery.toMillis(), checkEvery.toMillis(), TimeUnit.MILLISECONDS);
    }

    public synchronized void stop() {
        if (scheduler != null) {
            scheduler.shutdownNow();
            try {
                scheduler.awaitTermination(5, TimeUnit.SECONDS); // no renewal may land after stop() returns
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            scheduler = null;
        }
    }

    private void safeTick() {
        try {
            tick();
        } catch (Throwable t) {
            log.error("lease renewal pass failed", t);
        }
    }

    private void safeCheck() {
        try {
            checkSelfFence();
        } catch (Throwable t) {
            log.error("self-fence check failed", t);
        }
    }
}
