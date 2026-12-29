package dev.dwe.server.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dwe.common.json.DweJson;
import dev.dwe.server.history.HistoryStore;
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

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    ShardBootstrap shardBootstrap(DataSource dataSource) {
        return new ShardBootstrap(dataSource);
    }

    @Bean
    ShardLeaseRepository shardLeaseRepository(
            DataSource dataSource,
            @Value("${dwe.shard.lease-ttl:30s}") Duration leaseTtl,
            @Value("${dwe.shard.lock-timeout:2s}") Duration lockTimeout) {
        return new ShardLeaseRepository(dataSource, leaseTtl, lockTimeout);
    }

    @Bean
    HistoryStore historyStore(DataSource dataSource) {
        return new HistoryStore(dataSource);
    }
}
