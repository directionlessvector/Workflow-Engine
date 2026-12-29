package dev.dwe.server.shard;

/** Acquire waited its {@code lock_timeout} behind an in-flight history write. Retry later. */
public class LeaseBusyException extends RuntimeException {

    public LeaseBusyException(int shardId) {
        super("shard " + shardId + " is busy with an in-flight write; acquire timed out");
    }
}
