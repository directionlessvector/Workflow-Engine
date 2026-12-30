package dev.dwe.server.shard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The routing function is part of the data layout: change it and every stored workflow is on the wrong shard. */
class ShardRouterTest {

    /** FNV-1a 64 over UTF-8, unsigned remainder. Vectors computed independently (Python), not by this code. */
    @Test
    void routingIsPinnedToKnownVectors() {
        var four = new ShardRouter(4);
        var many = new ShardRouter(512);
        assertEquals(1, four.shardOf(""));
        assertEquals(293, many.shardOf(""));
        assertEquals(0, four.shardOf("a"));
        assertEquals(140, many.shardOf("a"));
        assertEquals(1, four.shardOf("order-1"));
        assertEquals(109, many.shardOf("order-1"));
        assertEquals(0, four.shardOf("order-2"));
        assertEquals(340, many.shardOf("order-2"));
        assertEquals(0, four.shardOf("wf-ünï"), "UTF-8, not the platform charset");
        assertEquals(284, many.shardOf("wf-ünï"));
        assertEquals(205, many.shardOf("order-12345"));
    }

    @Test
    void aHashWithTheTopBitSetIsNotNegative() {
        // 0xcbf29ce484222325 (the hash of "") and 0xaf63dc4c8601ec8c ("a") are negative as signed longs
        assertEquals(293, new ShardRouter(512).shardOf(""));
        assertEquals(140, new ShardRouter(512).shardOf("a"));
    }

    @Test
    void tenThousandIdsSpreadOverEightShardsWithinTwentyPercentOfEven() {
        var router = new ShardRouter(8);
        int[] counts = new int[8];
        IntStream.range(0, 10_000).forEach(i -> counts[router.shardOf("order-" + i)]++);
        for (int c : counts) {
            assertTrue(c > 1000 && c < 1500, "uneven spread: " + java.util.Arrays.toString(counts));
        }
    }

    @Test
    void theShardCountMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> new ShardRouter(0));
    }
}
