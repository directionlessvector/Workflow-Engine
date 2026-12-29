package dev.dwe.server.shard;

/** Everything a history write needs to know about the shard it writes to. */
public record ShardContext(int shardId, long rangeId, TaskIdAllocator taskIds) {

    public static ShardContext of(ShardLease lease) {
        return new ShardContext(lease.shardId(), lease.rangeId(), new TaskIdAllocator(lease.rangeId()));
    }
}
