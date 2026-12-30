package dev.dwe.sim;

import java.util.HashMap;
import java.util.Map;

/** One cluster per shape for the whole test JVM: a Spring start per seed would dominate every run. */
final class Clusters {

    private static final Map<String, SimCluster> BY_SHAPE = new HashMap<>();

    private Clusters() {}

    static synchronized SimCluster get(int servers, int shards) {
        return BY_SHAPE.computeIfAbsent(servers + "x" + shards,
                k -> SimCluster.start(SimCluster.Options.of(0).withServers(servers).withShards(shards)));
    }
}
