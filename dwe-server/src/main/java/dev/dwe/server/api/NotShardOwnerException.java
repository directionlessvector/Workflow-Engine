package dev.dwe.server.api;

/** A forwarded request reached a server that does not own the shard: refuse, never forward a second time (ADR-024). */
class NotShardOwnerException extends RuntimeException {
    NotShardOwnerException(int shardId) {
        super("this server does not own shard " + shardId);
    }
}
