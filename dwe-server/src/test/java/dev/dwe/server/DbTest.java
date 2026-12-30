package dev.dwe.server;

import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Base for tests that need the real schema in a real Postgres. Every test starts from empty
 * tables, including {@code shards}, so a test sets up exactly the shard state it means to.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"dwe.shard.auto-start=false", "dwe.matching.poll-timeout=500ms", "dwe.timer.dispatcher=false"})
@Import(PostgresContainerConfig.class)
public abstract class DbTest {

    @Autowired
    protected DataSource dataSource;

    @Autowired
    protected JdbcTemplate jdbc;

    /** A server an earlier test started keeps acquiring and renewing in the background: stop it before the tables are reset. */
    @Autowired
    private dev.dwe.server.shard.ShardManager leftoverServer;

    @BeforeEach
    void resetDatabase() {
        leftoverServer.stop();
        jdbc.execute("TRUNCATE history_events, transfer_tasks, timer_tasks, activity_state,"
                + " workflow_executions, shards");
    }

    /** A connection outside the pool, for observers that must not compete with the writers. */
    protected Connection directConnection() throws SQLException {
        HikariDataSource pool = dataSource.unwrap(HikariDataSource.class);
        return DriverManager.getConnection(pool.getJdbcUrl(), pool.getUsername(), pool.getPassword());
    }
}
