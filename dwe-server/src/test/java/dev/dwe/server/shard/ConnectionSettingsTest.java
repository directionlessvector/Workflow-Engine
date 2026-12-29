package dev.dwe.server.shard;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.dwe.server.DbTest;
import org.junit.jupiter.api.Test;

/** ADR-015: a frozen owner's open transaction must not hold its shard lock past the lease. */
class ConnectionSettingsTest extends DbTest {

    @Test
    void everyServerConnectionKillsIdleTransactionsAfterTenSeconds() {
        assertEquals("10s", jdbc.queryForObject("SHOW idle_in_transaction_session_timeout", String.class));
    }
}
