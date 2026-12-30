package dev.dwe.server.api;

import dev.dwe.common.api.TopologyResponse;
import dev.dwe.server.shard.OwnerDirectory;
import dev.dwe.server.shard.ShardManager;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Not part of the workflow API: workers read it to find the servers to poll (ADR-024). Always read from the table. */
@RestController
class TopologyController {

    private final OwnerDirectory directory;
    private final ShardManager shards;

    TopologyController(OwnerDirectory directory, ShardManager shards) {
        this.directory = directory;
        this.shards = shards;
    }

    @GetMapping("/internal/topology")
    TopologyResponse topology() {
        var owners = directory.liveOwners().entrySet().stream()
                .map(e -> new TopologyResponse.Owner(e.getKey(), e.getValue())).toList();
        return new TopologyResponse(shards.shardCount(), owners);
    }
}
