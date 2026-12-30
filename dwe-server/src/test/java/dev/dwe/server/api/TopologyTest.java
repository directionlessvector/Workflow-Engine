package dev.dwe.server.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.dwe.common.api.TopologyResponse;
import dev.dwe.server.DbTest;
import dev.dwe.server.shard.ShardBootstrap;
import dev.dwe.server.shard.ShardLeaseRepository;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.test.context.TestPropertySource;

/** What workers read to find the servers to poll: who owns which shards right now. */
@TestPropertySource(properties = "dwe.shard.count=4")
class TopologyTest extends DbTest {

    @Autowired
    TestRestTemplate rest;

    @Autowired
    ShardLeaseRepository leases;

    @Test
    void topologyListsEachOwnerWithItsShardsAndTheShardCount() {
        new ShardBootstrap(dataSource).bootstrap(4);
        leases.acquire(0, "a", null, "http://a:8080", Duration.ofSeconds(2)).orElseThrow();
        leases.acquire(1, "b", null, "http://b:8080", Duration.ofSeconds(2)).orElseThrow();
        leases.acquire(2, "a", null, "http://a:8080", Duration.ofSeconds(2)).orElseThrow();
        // shard 3 is unowned

        TopologyResponse topology = rest.getForObject("/internal/topology", TopologyResponse.class);

        assertEquals(4, topology.shardCount());
        assertEquals(List.of(
                new TopologyResponse.Owner("http://a:8080", List.of(0, 2)),
                new TopologyResponse.Owner("http://b:8080", List.of(1))), topology.owners());
    }

    @Test
    void anExpiredOwnerIsNotListedAndTheAnswerIsNeverStale() {
        new ShardBootstrap(dataSource).bootstrap(4);
        leases.acquire(0, "a", null, "http://a:8080", Duration.ofSeconds(2)).orElseThrow();
        assertEquals(1, rest.getForObject("/internal/topology", TopologyResponse.class).owners().size());

        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second'");

        assertEquals(List.of(), rest.getForObject("/internal/topology", TopologyResponse.class).owners(),
                "workers must not be sent to a server whose lease has run out, whatever the directory cache holds");
    }
}
