package dev.dwe.server.matching;

import dev.dwe.server.history.TransferTask;
import java.time.Duration;
import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

/**
 * In-process matching: FIFO queues of transfer tasks, one per (kind, task queue), and long-poll.
 *
 * <p>A queue is only a cache of the outbox. The {@code transfer_tasks} row stays in Postgres until
 * the Started event is appended (ADR-016), so everything here can be rebuilt after a restart with
 * {@link #reset}. A poller that has timed out is no longer waiting on its queue, so it can never
 * be handed a task.
 */
@Component
public class MatchingService {

    private record Key(int kind, String taskQueue) {}

    private record Ref(int shardId, long taskId) {
        static Ref of(TransferTask t) {
            return new Ref(t.shardId(), t.taskId());
        }
    }

    private static final class Queue {
        final LinkedBlockingQueue<TransferTask> tasks = new LinkedBlockingQueue<>();
        final AtomicInteger waiting = new AtomicInteger();
    }

    private final ConcurrentHashMap<Key, Queue> queues = new ConcurrentHashMap<>();
    /** Shards this server gave up: a late push (a requeue after a failed start) for one is refused. */
    private final java.util.Set<Integer> dropped = ConcurrentHashMap.newKeySet();
    /** Tasks sitting in a queue, and tasks a poller took whose start write has not finished: the scan skips both. */
    private final java.util.Set<Ref> queued = ConcurrentHashMap.newKeySet();
    /** A count, not a flag: a requeued task can be taken by a second poller before the first one's release runs. */
    private final ConcurrentHashMap<Ref, Integer> beingStarted = new ConcurrentHashMap<>();

    private Queue queue(int kind, String taskQueue) {
        return queues.computeIfAbsent(new Key(kind, taskQueue), k -> new Queue());
    }

    /** Call after the transaction that created the task has committed, never before. */
    public synchronized void push(TransferTask task) { // synchronized with dropShard: no task lands in a queue the drop already swept
        if (dropped.contains(task.shardId())) {
            return;
        }
        if (queued.add(Ref.of(task))) { // a task is queued at most once
            queue(task.kind(), task.taskQueue()).tasks.add(task);
        }
    }

    /**
     * The scan's push: queues the task unless it is already queued or a poller is starting it. Returns whether it queued.
     * Atomic with {@link #poll}'s hand-over, so a task is never in neither place while the scan looks.
     */
    public synchronized boolean pushIfAbsent(TransferTask task) {
        Ref ref = Ref.of(task);
        if (dropped.contains(task.shardId()) || queued.contains(ref) || beingStarted.containsKey(ref)) {
            return false;
        }
        push(task);
        return true;
    }

    /** The poller that took {@code task} has finished with it: started it, found it stale, or requeued it. */
    public void release(TransferTask task) {
        beingStarted.computeIfPresent(Ref.of(task), (r, n) -> n > 1 ? n - 1 : null);
    }

    /** Waits up to {@code timeout} for a task. Empty means the timeout passed. */
    public Optional<TransferTask> poll(int kind, String taskQueue, Duration timeout) throws InterruptedException {
        Queue q = queue(kind, taskQueue);
        q.waiting.incrementAndGet();
        try {
            TransferTask task = q.tasks.poll(timeout.toNanos(), TimeUnit.NANOSECONDS);
            if (task != null) {
                beingStarted.merge(Ref.of(task), 1, Integer::sum); // before it leaves `queued`: the scan always sees it in one of the two
                queued.remove(Ref.of(task));
            }
            return Optional.ofNullable(task);
        } finally {
            q.waiting.decrementAndGet();
        }
    }

    public int pending(int kind, String taskQueue) {
        return queue(kind, taskQueue).tasks.size();
    }

    public int waiting(int kind, String taskQueue) {
        return queue(kind, taskQueue).waiting.get();
    }

    /** Replaces what is queued for one shard with {@code tasks}, leaving other shards alone. */
    public synchronized void loadShard(int shardId, Collection<TransferTask> tasks) {
        dropShard(shardId);
        dropped.remove(shardId);
        tasks.stream().sorted(Comparator.comparingLong(TransferTask::taskId)).forEach(this::push);
    }

    /** Forgets every queued task of a shard this server no longer owns. */
    public synchronized void dropShard(int shardId) {
        dropped.add(shardId);
        queues.values().forEach(q -> q.tasks.removeIf(t -> t.shardId() == shardId));
        queued.removeIf(r -> r.shardId() == shardId);
    }

    /** Drops everything in memory and loads {@code tasks} in task-id order. Used at startup. */
    public synchronized void reset(Collection<TransferTask> tasks) {
        queues.values().forEach(q -> q.tasks.clear());
        queued.clear();
        tasks.stream().sorted(Comparator.comparingLong(TransferTask::taskId)).forEach(this::push);
    }
}
