package dev.dwe.server.shard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.server.DbTest;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ShardBootstrapTest extends DbTest {

    private final Duration ttl = Duration.ofSeconds(30);

    @Test
    void createsAnUnownedExpiredRowForEveryShard() {
        new ShardBootstrap(dataSource).bootstrap(4);

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT shard_id, range_id, owner_id, lease_expires_at < now() AS expired FROM shards ORDER BY shard_id");
        assertEquals(4, rows.size());
        for (int i = 0; i < 4; i++) {
            assertEquals(i, rows.get(i).get("shard_id"));
            assertEquals(0L, rows.get(i).get("range_id"));
            assertNull(rows.get(i).get("owner_id"));
            assertTrue((Boolean) rows.get(i).get("expired"), "a fresh shard must be acquirable at once");
        }
    }

    @Test
    void runningItAgainKeepsTheLiveLeaseAndRangeId() {
        var bootstrap = new ShardBootstrap(dataSource);
        bootstrap.bootstrap(1);
        var leases = new ShardLeaseRepository(dataSource, ttl, Duration.ofSeconds(2));
        long range = leases.acquire(0, "owner-a", null).orElseThrow().rangeId();

        bootstrap.bootstrap(1);

        assertEquals(range, jdbc.queryForObject("SELECT range_id FROM shards WHERE shard_id = 0", Long.class));
        assertEquals("owner-a", jdbc.queryForObject("SELECT owner_id FROM shards WHERE shard_id = 0", String.class));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM shards", Integer.class));
    }
}
