package dev.dwe.server.history;

/** Step (a) failed: this owner no longer holds the shard. It must shut the shard down. */
public class FencedException extends RuntimeException {

    public FencedException(int shardId, long ownRangeId, Long currentRangeId) {
        super("shard " + shardId + " fenced: own range_id=" + ownRangeId + ", current range_id=" + currentRangeId);
    }
}
