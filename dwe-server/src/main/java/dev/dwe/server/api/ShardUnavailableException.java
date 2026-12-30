package dev.dwe.server.api;

/** No server can be reached that owns the shard right now. Retryable: the client sends the same request again. */
class ShardUnavailableException extends RuntimeException {
    ShardUnavailableException(int shardId, String reason) {
        super("shard " + shardId + " is unavailable: " + reason);
    }
}
