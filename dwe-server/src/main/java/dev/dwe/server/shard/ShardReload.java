package dev.dwe.server.shard;

/** How long one shard took to become serving after its lease was won, split by phase (nanoseconds). */
public record ShardReload(int shardId, long rangeId, long transferLoadNanos, long timerLoadNanos, long resetNanos, long totalNanos) {}
