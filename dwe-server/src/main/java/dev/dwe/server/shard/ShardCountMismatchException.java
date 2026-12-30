package dev.dwe.server.shard;

/** The configured shard count differs from the one the database was created with (ADR-022). */
public class ShardCountMismatchException extends IllegalStateException {

    public ShardCountMismatchException(int configured, int stored) {
        super("dwe.shard.count=" + configured + " but the database holds " + stored
                + " shards; the count is fixed for the life of the data");
    }
}
