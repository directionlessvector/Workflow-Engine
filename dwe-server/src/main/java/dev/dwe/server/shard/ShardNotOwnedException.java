package dev.dwe.server.shard;

/** This server does not currently own the shard a request or task belongs to. */
public class ShardNotOwnedException extends IllegalStateException {

    private final int shardId;

    public ShardNotOwnedException(int shardId) {
        super("shard " + shardId + " is not owned by this server");
        this.shardId = shardId;
    }

    public int shardId() {
        return shardId;
    }
}
