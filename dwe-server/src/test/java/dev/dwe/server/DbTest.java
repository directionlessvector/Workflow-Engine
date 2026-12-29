package dev.dwe.server;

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
@SpringBootTest
@Import(PostgresContainerConfig.class)
public abstract class DbTest {

    @Autowired
    protected DataSource dataSource;

    @Autowired
    protected JdbcTemplate jdbc;

    @BeforeEach
    void resetDatabase() {
        jdbc.execute("TRUNCATE history_events, transfer_tasks, timer_tasks, activity_state,"
                + " workflow_executions, shards");
    }
}
