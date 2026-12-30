package dev.dwe.server.shard;

import java.nio.charset.StandardCharsets;

/**
 * {@code workflow_id -> shard}: FNV-1a 64-bit over the UTF-8 bytes, unsigned remainder by the shard
 * count (ADR-022). It is part of the data layout, not a tuning knob: a different function or count
 * puts every stored workflow on the wrong shard, which is why the count is fixed and checked at start-up.
 * Chosen over {@code String.hashCode} because that one is specified only for Java and is weak in
 * its low bits; this one is a few lines, stable, and reproducible in any language.
 */
public final class ShardRouter {

    private static final long OFFSET = 0xcbf29ce484222325L;
    private static final long PRIME = 0x100000001b3L;

    private final int shardCount;

    public ShardRouter(int shardCount) {
        if (shardCount < 1) {
            throw new IllegalArgumentException("shard count must be positive: " + shardCount);
        }
        this.shardCount = shardCount;
    }

    public int shardCount() {
        return shardCount;
    }

    public int shardOf(String workflowId) {
        long h = OFFSET;
        for (byte b : workflowId.getBytes(StandardCharsets.UTF_8)) {
            h ^= (b & 0xffL);
            h *= PRIME;
        }
        return (int) Long.remainderUnsigned(h, shardCount);
    }
}
