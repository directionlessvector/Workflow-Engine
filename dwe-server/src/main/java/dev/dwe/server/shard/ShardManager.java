package dev.dwe.server.shard;

import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.matching.MatchingService;
import dev.dwe.server.timer.TimerProcessor;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Phase 1 owns exactly one shard. {@link #start} is the whole startup path: create the shard rows,
 * acquire shard 0 (waiting out a previous owner's lease), and rebuild matching from the outbox.
 * No renewal loop or failover yet: those are Phase 3.
 */
@Component
public class ShardManager {

    private final ShardBootstrap bootstrap;
    private final ShardLeaseRepository leases;
    private final HistoryStore history;
    private final MatchingService matching;
    private final TimerProcessor timers;
    private final boolean runDispatcher;
    private final int shardCount;
    private final Duration acquireGiveUp;

    private volatile ShardContext shard;

    public ShardManager(
            ShardBootstrap bootstrap,
            ShardLeaseRepository leases,
            HistoryStore history,
            MatchingService matching,
            TimerProcessor timers,
            @Value("${dwe.timer.dispatcher:true}") boolean runDispatcher,
            @Value("${dwe.shard.count:1}") int shardCount,
            @Value("${dwe.shard.acquire-give-up:60s}") Duration acquireGiveUp) {
        this.bootstrap = bootstrap;
        this.leases = leases;
        this.history = history;
        this.matching = matching;
        this.timers = timers;
        this.runDispatcher = runDispatcher;
        this.shardCount = shardCount;
        this.acquireGiveUp = acquireGiveUp;
    }

    public void start() {
        bootstrap.bootstrap(shardCount);
        String owner = "server-" + UUID.randomUUID();
        long deadline = System.nanoTime() + acquireGiveUp.toNanos();
        ShardLease lease;
        while (true) {
            try {
                var acquired = leases.acquire(0, owner, null);
                if (acquired.isPresent()) {
                    lease = acquired.get();
                    break;
                }
            } catch (LeaseBusyException busy) {
                // an in-flight write held the shard lock past lock_timeout: try again
            }
            if (System.nanoTime() > deadline) {
                throw new IllegalStateException("shard 0 is still leased to another owner");
            }
            try {
                Thread.sleep(250);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted while waiting for shard 0", e);
            }
        }
        ShardContext context = ShardContext.of(lease);
        matching.reset(history.loadTransferTasks(context.shardId()));
        timers.reset(history.loadTimers(context.shardId()));
        if (runDispatcher) {
            timers.start();
        }
        this.shard = context;
    }

    /** The shard a workflow id lives on. One shard in Phase 1. */
    public ShardContext shardFor(String workflowId) {
        ShardContext s = shard;
        if (s == null) {
            throw new IllegalStateException("the shard is not acquired yet");
        }
        return s;
    }
}
