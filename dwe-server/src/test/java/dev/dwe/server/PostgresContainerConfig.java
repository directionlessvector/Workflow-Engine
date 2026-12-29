package dev.dwe.server;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * A real Postgres for Spring tests, wired in through {@code @ServiceConnection} so the datasource
 * points at the container with no property plumbing. The history path is never tested against a
 * mocked database: the conditional writes are the thing under test.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresContainerConfig {

    /** Keep in step with docker-compose.yml. */
    public static final DockerImageName IMAGE = DockerImageName.parse("postgres:16");

    @Bean
    @ServiceConnection
    PostgreSQLContainer<?> postgres() {
        return new PostgreSQLContainer<>(IMAGE);
    }
}
