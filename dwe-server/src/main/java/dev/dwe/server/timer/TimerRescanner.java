package dev.dwe.server.timer;

import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.history.TimerTask;
import dev.dwe.server.shard.ShardManager;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Finds timer rows whose in-memory schedule was lost (ADR-031), the timer counterpart of {@code TransferScanner}.
 *
 * <p>A timer is scheduled in memory only after the transaction that wrote its row returns normally. If the commit
 * applied and then reported failure, the row is durable and the schedule never happened; nothing else re-finds it
 * until the shard is next adopted. Per owned shard, a pass reads timer rows overdue by {@code grace} (by the injected
 * clock, never the database's) and hands each to {@link TimerProcessor#scheduleIfAbsent}, which skips what the heap
 * holds or is firing. A keyset cursor makes passes walk through a backlog instead of re-reading its head, so rows that
 * keep failing cannot starve newer ones. It only reads; a timer it schedules is fired by the processor like any other,
 * and firing a timer twice is harmless (every handler consumes its own row in its own transaction).
 */
@Component
public class TimerRescanner {

    private static final Logger log = LoggerFactory.getLogger(TimerRescanner.class);

    private final HistoryStore history;
    private final TimerProcessor processor;
    private final Supplier<Set<Integer>> ownedShards;
    private final Clock clock;
    private final Duration grace;
    private final Duration interval;
    private final int batch;
    private final Map<Integer, TimerTask> cursors = new HashMap<>();
    private Thread thread;
    private boolean enabled; // set by the Spring constructor only; tests and the sim call rescanOnce() by hand

    @Autowired
    public TimerRescanner(HistoryStore history, TimerProcessor processor, ShardManager shards, Clock clock,
            @Value("${dwe.timer.rescan-grace:2s}") Duration grace,
            @Value("${dwe.timer.rescan-interval:1s}") Duration interval,
            @Value("${dwe.timer.rescan-batch:500}") int batch,
            @Value("${dwe.timer.rescan-enabled:true}") boolean enabled,
            @Value("${dwe.shard.background:true}") boolean background) {
        this(history, processor, shards::ownedShardIds, clock, grace, interval, batch);
        this.enabled = enabled && background;
    }

    public TimerRescanner(HistoryStore history, TimerProcessor processor, Supplier<Set<Integer>> ownedShards, Clock clock,
            Duration grace, Duration interval, int batch) {
        this.history = history;
        this.processor = processor;
        this.ownedShards = ownedShards;
        this.clock = clock;
        this.grace = grace;
        this.interval = interval;
        this.batch = batch;
    }

    /** One pass over every shard this server owns. Returns how many timers it scheduled. */
    public synchronized int rescanOnce() {
        Set<Integer> owned = ownedShards.get();
        cursors.keySet().retainAll(owned); // a cursor of a shard seen as unowned is dropped; a stale one is harmless (new rows sort after it, and a short batch ends the cycle)
        Instant cutoff = clock.instant().minus(grace);
        int scheduled = 0;
        for (int shardId : owned) {
            List<TimerTask> rows;
            try {
                rows = history.loadTimersDueBy(shardId, cutoff, cursors.get(shardId), batch);
            } catch (RuntimeException e) { // one unreadable shard must not hide the others
                log.warn("timer rescan could not read shard_id={}: {}", shardId, e.toString());
                continue;
            }
            for (TimerTask row : rows) {
                if (processor.scheduleIfAbsent(row)) {
                    scheduled++;
                    log.warn("timer rescan scheduled a timer whose schedule was lost shard_id={} task_id={} kind={} workflow_id={}",
                            shardId, row.taskId(), row.kind(), row.workflowId());
                }
            }
            // a full batch: carry on after its last row next time; a short one ends the cycle, so the next pass starts over
            if (rows.size() >= batch) {
                cursors.put(shardId, rows.get(rows.size() - 1));
            } else {
                cursors.remove(shardId);
            }
        }
        return scheduled;
    }

    @PostConstruct
    void start() {
        if (!enabled) {
            return;
        }
        thread = Thread.ofPlatform().daemon().name("timer-rescanner").start(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    Thread.sleep(interval);
                    rescanOnce();
                } catch (InterruptedException e) {
                    return;
                } catch (Throwable e) { // like runDue: an Error must not end the rescanner
                    log.warn("timer rescan failed: {}", e.toString());
                }
            }
        });
    }

    @PreDestroy
    void stop() {
        if (thread != null) {
            thread.interrupt();
        }
    }
}
