package dev.dwe.server.shard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

import com.zaxxer.hikari.HikariDataSource;
import dev.dwe.server.DbTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.Test;

/** ADR-015: a frozen owner's open transaction must not hold its shard lock past the lease. */
class ConnectionSettingsTest extends DbTest {

    @Test
    void everyServerConnectionKillsIdleTransactionsAfterTenSeconds() {
        assertEquals("10s", jdbc.queryForObject("SHOW idle_in_transaction_session_timeout", String.class));
    }

    @Autowired
    LeasePool leasePool;

    /** Renewal must not queue for a connection behind history writes, so it has a pool of its own. */
    @Test
    void leaseTrafficHasItsOwnTwoConnectionPoolWithTheSameIdleTimeout() throws Exception {
        HikariDataSource lease = leasePool.dataSource().unwrap(HikariDataSource.class);
        HikariDataSource main = dataSource.unwrap(HikariDataSource.class);

        assertEquals(2, lease.getMaximumPoolSize());
        assertNotSame(main, lease);
        try (var c = lease.getConnection();
                var rs = c.createStatement().executeQuery("SHOW idle_in_transaction_session_timeout")) {
            rs.next();
            assertEquals("10s", rs.getString(1));
        }
    }
}
