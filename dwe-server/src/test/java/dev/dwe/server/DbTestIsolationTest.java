package dev.dwe.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.dwe.server.shard.ShardBootstrap;
import dev.dwe.server.shard.ShardManager;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * A server one test started keeps acquiring shards in the background (every second) and renews on a timer. The next test, which
 * truncates and re-bootstraps the shard rows, must not find them taken by that leftover.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@org.springframework.test.context.TestPropertySource(properties = "dwe.shard.lease-ttl=3s") // renews every 1 s, so a leftover notices within seconds
class DbTestIsolationTest extends DbTest {

    @Autowired
    ShardManager shards;

    @Test
    @Order(1)
    void oneTestStartsTheServerAndLeavesItRunning() {
        shards.start();
    }

    @Test
    @Order(2)
    void theNextTestsShardRowsAreNotTakenByTheLeftoverServer() throws Exception {
        new ShardBootstrap(dataSource).bootstrap(1);

        Thread.sleep(3_500); // the leftover's renewal fails at about 1 s, it relinquishes, and its next acquire tick would take the shard

        assertEquals(0L, jdbc.queryForObject("SELECT range_id FROM shards WHERE shard_id = 0", Long.class),
                "a server left running by an earlier test acquired the shard");
    }
}
