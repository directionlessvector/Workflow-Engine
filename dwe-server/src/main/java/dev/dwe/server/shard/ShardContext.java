package dev.dwe.server.shard;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Everything a history write needs to know about the shard it writes to.
 *
 * <p>{@code writeLock} is the one in-process lock per shard (ADR-015): a write that allocates task
 * ids takes it before the first allocation and releases it only after its transaction has
 * committed or rolled back, so writes to a shard commit in {@code task_id} order. {@code lost} is
 * set once when this server stops treating the shard as its own (ADR-025).
 */
public record ShardContext(
        int shardId, long rangeId, TaskIdAllocator taskIds, ReentrantLock writeLock, AtomicBoolean lost) {

    public ShardContext(int shardId, long rangeId, TaskIdAllocator taskIds, ReentrantLock writeLock) {
        this(shardId, rangeId, taskIds, writeLock, new AtomicBoolean());
    }


    public static ShardContext of(ShardLease lease) {
        return new ShardContext(lease.shardId(), lease.rangeId(), new TaskIdAllocator(lease.rangeId()), new ReentrantLock());
    }
}
