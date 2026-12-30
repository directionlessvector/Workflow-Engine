package dev.dwe.common.api;

import java.util.List;

/** Who serves which shards right now, so a worker can long-poll each owner directly (ADR-024). */
public record TopologyResponse(int shardCount, List<Owner> owners) {

    /** {@code address} is a base URL; {@code shards} are ascending. */
    public record Owner(String address, List<Integer> shards) {}
}
