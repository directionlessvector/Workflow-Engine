package dev.dwe.server.shard;

/** What an owner holds after a successful acquire. {@code rangeId} is the fencing token. */
public record ShardLease(int shardId, long rangeId, String ownerId) {}
