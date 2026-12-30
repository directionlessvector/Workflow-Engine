package dev.dwe.server.matching;

import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.history.TransferTask;
import dev.dwe.server.shard.ShardManager;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Finds outbox rows whose in-memory push was lost (ADR-016, no ack level).
 *
 * <p>A task is pushed to matching after its transaction commits and loaded when a shard is acquired; nothing else
 * re-finds a row whose push was lost while the process lives. Every {@code transfer_tasks} row is deleted by the
 * transaction that appends the task's Started event, so the rows that remain are exactly the tasks still to deliver.
 * Per owned shard the scan reads the remaining rows older than {@code age} and queues each one that matching does
 * not already hold (queued, or taken by a poller whose start write has not finished). A lost push is neither, so
 * it is queued by the next scan; a stale row that slips through is dropped by the start path like any other.
 */
@Component
public class TransferScanner {

    private static final Logger log = LoggerFactory.getLogger(TransferScanner.class);

    private final HistoryStore history;
    private final MatchingService matching;
    private final Supplier<Set<Integer>> ownedShards;
    private final Duration age;
    private final Duration interval;
    private Thread thread;
    private boolean enabled; // set by the Spring constructor only; tests drive scanOnce() by hand

    @Autowired
    public TransferScanner(HistoryStore history, MatchingService matching, ShardManager shards,
            @Value("${dwe.transfer.scan-age:2s}") Duration age,
            @Value("${dwe.transfer.scan-interval:1s}") Duration interval,
            @Value("${dwe.transfer.scan-enabled:true}") boolean enabled) {
        this(history, matching, shards::ownedShardIds, age, interval);
        this.enabled = enabled;
    }

    public TransferScanner(HistoryStore history, MatchingService matching, Supplier<Set<Integer>> ownedShards,
            Duration age, Duration interval) {
        this.history = history;
        this.matching = matching;
        this.ownedShards = ownedShards;
        this.age = age;
        this.interval = interval;
    }

    /** One pass over every shard this server owns. Returns how many tasks it queued. */
    public int scanOnce() {
        int queued = 0;
        for (int shardId : ownedShards.get()) {
            for (TransferTask task : history.loadTransferTasksOlderThan(shardId, age)) {
                if (matching.pushIfAbsent(task)) {
                    queued++;
                    log.warn("transfer scan re-queued a task whose push was lost shard_id={} task_id={} workflow_id={}",
                            shardId, task.taskId(), task.workflowId());
                }
            }
        }
        return queued;
    }

    @PostConstruct
    void start() {
        if (!enabled) {
            return;
        }
        thread = Thread.ofPlatform().daemon().name("transfer-scanner").start(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    Thread.sleep(interval);
                    scanOnce();
                } catch (InterruptedException e) {
                    return;
                } catch (RuntimeException e) {
                    log.warn("transfer scan failed: {}", e.toString());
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
