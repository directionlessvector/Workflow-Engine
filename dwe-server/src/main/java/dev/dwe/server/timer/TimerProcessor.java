package dev.dwe.server.timer;

import dev.dwe.server.history.FencedException;
import dev.dwe.server.history.TimerTask;
import dev.dwe.server.shard.ShardNotOwnedException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.function.Consumer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * In-memory timers: a min-heap on fire time and one dispatcher thread. Like matching, it is only a
 * cache: the {@code timer_tasks} row is the authority and everything here is rebuilt from the table
 * with {@link #reset} at startup. A timer fires at or after its time, never before: the dispatcher
 * waits on the clock, and {@link #runDue} compares against the clock again before firing. A handler
 * that throws is retried after {@code retryDelay}, never dropped.
 */
@Component
public class TimerProcessor {

    private static final System.Logger LOG = System.getLogger(TimerProcessor.class.getName());

    private record Entry(Instant fireAt, long taskId, TimerTask task) {}

    /** Task ids are per shard, so a timer is identified by both. */
    private record Key(int shardId, long taskId) {
        static Key of(TimerTask t) {
            return new Key(t.shardId(), t.taskId());
        }
    }

    private final Clock clock;
    private final Duration retryDelay;
    private final PriorityQueue<Entry> heap =
            new PriorityQueue<>(Comparator.comparing(Entry::fireAt).thenComparingLong(Entry::taskId));
    private final java.util.Set<Integer> dropped = new java.util.HashSet<>();
    private volatile Consumer<TimerTask> handler = t -> {};
    private Thread dispatcher;
    private boolean running;

    public TimerProcessor(Clock clock, @Value("${dwe.timer.retry-delay:1s}") Duration retryDelay) {
        this.clock = clock;
        this.retryDelay = retryDelay;
    }

    public void setHandler(Consumer<TimerTask> handler) {
        this.handler = handler;
    }

    /** Everything in the heap or being fired. A timer is never in the heap twice (ADR-031). Guarded by {@code this}. */
    private final java.util.Set<Key> known = new java.util.HashSet<>();

    /** Call after the transaction that wrote the timer row has committed, never before. A timer already known is not added again. */
    public synchronized void schedule(TimerTask task) {
        scheduleIfAbsent(task);
    }

    /** The rescan's schedule: adds the timer unless the heap holds it, it is being fired, or its shard was dropped. Returns whether it added. */
    public synchronized boolean scheduleIfAbsent(TimerTask task) {
        if (dropped.contains(task.shardId()) || !known.add(Key.of(task))) {
            return false;
        }
        heap.add(new Entry(task.fireAt(), task.taskId(), task));
        notifyAll();
        return true;
    }

    private synchronized void forget(TimerTask task) {
        known.remove(Key.of(task));
    }

    /** Drops everything in memory and loads {@code timers}. Used at startup. */
    public synchronized void reset(Collection<TimerTask> timers) {
        heap.clear();
        known.clear();
        timers.forEach(t -> {
            if (known.add(Key.of(t))) {
                heap.add(new Entry(t.fireAt(), t.taskId(), t));
            }
        });
        notifyAll();
    }

    /** Replaces the timers held for one shard with {@code timers}, leaving other shards alone. */
    public synchronized void loadShard(int shardId, Collection<TimerTask> timers) {
        dropShard(shardId);
        dropped.remove(shardId);
        timers.forEach(t -> {
            if (known.add(Key.of(t))) {
                heap.add(new Entry(t.fireAt(), t.taskId(), t));
            }
        });
        notifyAll();
    }

    /** Forgets every timer of a shard this server no longer owns. */
    public synchronized void dropShard(int shardId) {
        dropped.add(shardId);
        heap.removeIf(e -> e.task().shardId() == shardId);
        known.removeIf(k -> k.shardId() == shardId);
    }

    /** The task ids held for one shard, in fire order. */
    public synchronized java.util.List<Long> pendingTaskIds(int shardId) {
        return heap.stream().filter(e -> e.task().shardId() == shardId)
                .sorted(Comparator.comparing(Entry::fireAt).thenComparingLong(Entry::taskId)).map(e -> e.task().taskId()).toList();
    }

    public synchronized Optional<Instant> nextFireAt() {
        return Optional.ofNullable(heap.peek()).map(Entry::fireAt);
    }

    /** Fires every timer that is due now, earliest first. Returns how many handlers ran to completion. */
    public int runDue() {
        int handled = 0;
        while (true) {
            Entry due;
            synchronized (this) {
                Entry head = heap.peek();
                if (head == null || head.fireAt().isAfter(clock.instant())) {
                    return handled;
                }
                due = heap.poll();
            }
            try {
                handler.accept(due.task());
                handled++;
                forget(due.task());
            } catch (FencedException | ShardNotOwnedException lost) {
                forget(due.task());
                // another owner holds the shard, or this server gave it up: the timer is theirs now, retrying
                // here would fire it a second time or loop forever (ADR-025)
                LOG.log(System.Logger.Level.WARNING, "timer " + due.taskId() + " dropped, shard is not ours: " + lost.getMessage());
            } catch (Throwable e) { // an Error (a failed assertion, a linkage error) must not end the dispatcher either
                LOG.log(System.Logger.Level.WARNING, "timer " + due.taskId() + " failed, retrying in " + retryDelay + ": " + e);
                synchronized (this) {
                    Instant retryAt = clock.instant().plus(retryDelay);
                    known.add(Key.of(due.task()));
                    heap.add(new Entry(retryAt, due.taskId(), due.task()));
                }
                return handled; // do not spin on a failing timer within one pass
            }
        }
    }

    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        dispatcher = Thread.ofPlatform().daemon().name("dwe-timer-dispatcher").start(this::dispatch);
    }

    public void stop() {
        Thread t;
        synchronized (this) {
            running = false;
            notifyAll();
            t = dispatcher;
            dispatcher = null;
        }
        if (t != null) {
            try {
                t.join(5000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void dispatch() {
        while (true) {
            synchronized (this) {
                if (!running) {
                    return;
                }
                Entry head = heap.peek();
                long waitMs = head == null ? 1000 : Math.max(1, Duration.between(clock.instant(), head.fireAt()).toMillis() + 1);
                if (head == null || head.fireAt().isAfter(clock.instant())) {
                    try {
                        wait(Math.min(waitMs, 1000));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                    continue;
                }
            }
            runDue();
        }
    }
}
