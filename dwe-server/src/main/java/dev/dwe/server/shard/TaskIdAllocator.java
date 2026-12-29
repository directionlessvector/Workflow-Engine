package dev.dwe.server.shard;

import java.util.concurrent.atomic.AtomicLong;

/**
 * {@code task_id = (range_id << 24) + counter}. The counter is in memory and starts at 0 for every
 * range, so ids increase across owners because {@code range_id} does. Ordering between writers is
 * the caller's job: see the per-shard lock in 02-data-model.md.
 */
public final class TaskIdAllocator {

    static final long RANGE_SIZE = 1L << 24;
    private static final long MAX_RANGE_ID = (1L << 39) - 1;

    private final long rangeId;
    private final long base;
    private final AtomicLong counter = new AtomicLong();

    public TaskIdAllocator(long rangeId) {
        if (rangeId < 1 || rangeId > MAX_RANGE_ID) {
            throw new IllegalArgumentException("range_id must be in 1.." + MAX_RANGE_ID + ": " + rangeId);
        }
        this.rangeId = rangeId;
        this.base = rangeId << 24;
    }

    /** How many ids this range has handed out. */
    public long issued() {
        return Math.min(counter.get(), RANGE_SIZE);
    }

    public long next() {
        long n = counter.getAndUpdate(c -> c < RANGE_SIZE ? c + 1 : c);
        if (n >= RANGE_SIZE) {
            throw new RangeExhaustedException(rangeId);
        }
        return base + n;
    }
}
