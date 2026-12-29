package dev.dwe.server.shard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TaskIdAllocatorTest {

    private static final long RANGE_SIZE = 1L << 24;

    @Test
    void idsAreRangePrefixedAndCountUpFromZero() {
        var ids = new TaskIdAllocator(3);
        assertEquals((3L << 24), ids.next());
        assertEquals((3L << 24) + 1, ids.next());
        assertEquals((3L << 24) + 2, ids.next());
    }

    @Test
    void aHigherRangeAlwaysYieldsHigherIdsThanAnyIdOfALowerRange() {
        var low = new TaskIdAllocator(5);
        long lastLow = 0;
        for (long i = 0; i < RANGE_SIZE; i++) {
            lastLow = low.next();
        }
        assertTrue(new TaskIdAllocator(6).next() > lastLow);
    }

    @Test
    void aRangeHoldsExactlyTwoToTheTwentyFourIdsThenRefuses() {
        var ids = new TaskIdAllocator(1);
        for (long i = 0; i < RANGE_SIZE; i++) {
            ids.next();
        }
        assertThrows(RangeExhaustedException.class, ids::next);
        assertThrows(RangeExhaustedException.class, ids::next);
    }

    @Test
    void aRangeIdThatWouldOverflowAPositiveBigintIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new TaskIdAllocator(1L << 39));
        assertTrue(new TaskIdAllocator((1L << 39) - 1).next() > 0);
    }

    @Test
    void rangeZeroIsRefusedBecauseNoShardIsEverAcquiredAtIt() {
        assertThrows(IllegalArgumentException.class, () -> new TaskIdAllocator(0));
    }
}
