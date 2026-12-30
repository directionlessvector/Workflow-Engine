package dev.dwe.server.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
import dev.dwe.common.json.DweJson;
import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.shard.LeasePool;
import dev.dwe.server.shard.OwnerDirectory;
import dev.dwe.server.shard.ShardBootstrap;
import dev.dwe.server.shard.ShardLeaseRepository;
import java.time.Clock;
import java.time.Duration;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class ServerConfig {

    /** The wire contract's mapper is the only one: stored histories and HTTP bodies must agree. */
    @Bean
    @Primary
    ObjectMapper objectMapper() {
        return DweJson.mapper();
    }

    /** Random in production; the simulation registers its own seeded source first (ADR-028). */
    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
    IdSource idSource() {
        return IdSource.random();
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
    Ticker ticker() {
        return Ticker.system();
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    ShardBootstrap shardBootstrap(DataSource dataSource) {
        return new ShardBootstrap(dataSource);
    }

    @Bean(destroyMethod = "close")
    LeasePool leasePool(
            DataSource mainPool,
            @Value("${dwe.db.idle-in-transaction-timeout:10s}") String idleInTransactionTimeout)
            throws java.sql.SQLException {
        HikariDataSource main = mainPool.unwrap(HikariDataSource.class);
        return new LeasePool(main.getJdbcUrl(), main.getUsername(), main.getPassword(),
                "SET idle_in_transaction_session_timeout = '" + idleInTransactionTimeout + "'");
    }

    @Bean
    ShardLeaseRepository shardLeaseRepository(
            LeasePool leasePool,
            @Value("${dwe.shard.lease-ttl:30s}") Duration leaseTtl,
            @Value("${dwe.shard.lock-timeout:2s}") Duration lockTimeout) {
        return new ShardLeaseRepository(leasePool.dataSource(), leaseTtl, lockTimeout);
    }

    @Bean
    OwnerDirectory ownerDirectory(DataSource dataSource, @Value("${dwe.directory.max-age:1s}") Duration maxAge) {
        return new OwnerDirectory(dataSource, System::nanoTime, maxAge);
    }

    @Bean
    HistoryStore historyStore(DataSource dataSource) {
        return new HistoryStore(dataSource);
    }
}
