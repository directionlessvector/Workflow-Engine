package dev.dwe.server.shard;

/** The range's 2^24 task ids are used up. The owner must roll its range over (acquire). */
public class RangeExhaustedException extends RuntimeException {

    public RangeExhaustedException(long rangeId) {
        super("range " + rangeId + " has no task ids left");
    }
}
