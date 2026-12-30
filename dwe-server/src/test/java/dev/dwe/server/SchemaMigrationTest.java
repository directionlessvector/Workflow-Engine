package dev.dwe.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Phase 0 exit criterion: a migration applied to a fresh container produces every table and index
 * in docs/02-data-model.md. Everything here is read back from the live database catalogs, never from
 * the migration file, so it fails if the SQL and the doc drift apart.
 *
 * <p>The expectations below are transcribed from the DDL in docs/02-data-model.md. If this test
 * fails, fix the migration to match the doc, or change the doc deliberately, in that order.
 */
class SchemaMigrationTest {

    private static PostgreSQLContainer<?> postgres;
    private static Connection conn;

    @BeforeAll
    static void migrateAFreshContainer() throws SQLException {
        postgres = new PostgreSQLContainer<>(PostgresContainerConfig.IMAGE);
        postgres.start();

        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration")
                .load()
                .migrate();

        conn = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }

    @AfterAll
    static void stop() throws SQLException {
        if (conn != null) {
            conn.close();
        }
        if (postgres != null) {
            postgres.stop();
        }
    }

    // ---------------------------------------------------------------- structure

    private record Col(String name, String type, boolean nullable, String defaultValue) {}

    private static Col col(String name, String type, boolean nullable) {
        return new Col(name, type, nullable, null);
    }

    private static Col col(String name, String type, boolean nullable, String defaultValue) {
        return new Col(name, type, nullable, defaultValue);
    }

    private static final String INT = "integer";
    private static final String BIGINT = "bigint";
    private static final String SMALLINT = "smallint";
    private static final String TEXT = "text";
    private static final String UUID_T = "uuid";
    private static final String TSTZ = "timestamp with time zone";
    private static final String JSONB = "jsonb";

    private static final Map<String, List<Col>> COLUMNS = new TreeMap<>(Map.of(
            "shards", List.of(
                    col("shard_id", INT, false),
                    col("range_id", BIGINT, false, "0"),
                    col("owner_id", TEXT, true),
                    col("lease_expires_at", TSTZ, false, "now()"),
                    col("transfer_ack_level", BIGINT, false, "0"),
                    col("timer_ack_level", TSTZ, false, "now()"),
                    col("owner_address", TEXT, true)), // V3, added after the table existed
            "workflow_executions", List.of(
                    col("shard_id", INT, false),
                    col("workflow_id", TEXT, false),
                    col("run_id", UUID_T, false),
                    col("workflow_type", TEXT, false),
                    col("task_queue", TEXT, false),
                    col("state", SMALLINT, false),
                    col("next_event_id", BIGINT, false),
                    col("last_event_time", TSTZ, false),
                    col("start_request_id", TEXT, true),
                    col("sticky_worker_id", TEXT, true),
                    col("sticky_expires_at", TSTZ, true),
                    col("search_run_started", TSTZ, false, "now()"),
                    col("wt_failures", INT, false, "0")),
            "history_events", List.of(
                    col("shard_id", INT, false),
                    col("workflow_id", TEXT, false),
                    col("run_id", UUID_T, false),
                    col("event_id", BIGINT, false),
                    col("event_type", SMALLINT, false),
                    col("event_time", TSTZ, false),
                    col("payload", JSONB, false)),
            "transfer_tasks", List.of(
                    col("shard_id", INT, false),
                    col("task_id", BIGINT, false),
                    col("kind", SMALLINT, false),
                    col("workflow_id", TEXT, false),
                    col("run_id", UUID_T, false),
                    col("scheduled_event_id", BIGINT, true),
                    col("task_queue", TEXT, false),
                    col("created_at", TSTZ, false, "now()")),
            "timer_tasks", List.of(
                    col("shard_id", INT, false),
                    col("task_id", BIGINT, false),
                    col("fire_at", TSTZ, false),
                    col("workflow_id", TEXT, false),
                    col("run_id", UUID_T, false),
                    col("kind", SMALLINT, false),
                    col("started_event_id", BIGINT, true),
                    col("attempt", INT, false, "1")),
            "activity_state", List.of(
                    col("shard_id", INT, false),
                    col("workflow_id", TEXT, false),
                    col("run_id", UUID_T, false),
                    col("scheduled_event_id", BIGINT, false),
                    col("attempt", INT, false, "1"),
                    col("idempotency_key", TEXT, false),
                    col("started_at", TSTZ, true),
                    col("heartbeat_at", TSTZ, true),
                    col("heartbeat_details", JSONB, true),
                    col("state", SMALLINT, false, "0"),
                    col("worker_id", TEXT, true))));

    private static final Map<String, List<String>> PRIMARY_KEYS = Map.of(
            "shards", List.of("shard_id"),
            "workflow_executions", List.of("shard_id", "workflow_id", "run_id"),
            "history_events", List.of("shard_id", "workflow_id", "run_id", "event_id"),
            "transfer_tasks", List.of("shard_id", "task_id"),
            "timer_tasks", List.of("shard_id", "task_id"),
            "activity_state", List.of("shard_id", "workflow_id", "run_id", "scheduled_event_id"));

    @Test
    void everyTableInTheDataModelExistsAndNothingElseDoes() throws SQLException {
        Set<String> actual = new TreeSet<>();
        try (Statement s = conn.createStatement();
                ResultSet rs = s.executeQuery("SELECT table_name FROM information_schema.tables "
                        + "WHERE table_schema = 'public' AND table_type = 'BASE TABLE'")) {
            while (rs.next()) {
                actual.add(rs.getString(1));
            }
        }
        actual.remove("flyway_schema_history");

        assertEquals(new TreeSet<>(COLUMNS.keySet()), actual);
    }

    @Test
    void everyTableHasExactlyTheColumnsTypesNullabilityAndDefaultsInTheDoc() throws SQLException {
        for (var table : COLUMNS.entrySet()) {
            List<Col> actual = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement("SELECT column_name, data_type, is_nullable, column_default "
                    + "FROM information_schema.columns WHERE table_schema = 'public' AND table_name = ? "
                    + "ORDER BY ordinal_position")) {
                ps.setString(1, table.getKey());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        actual.add(new Col(
                                rs.getString(1), rs.getString(2), "YES".equals(rs.getString(3)), rs.getString(4)));
                    }
                }
            }
            assertEquals(table.getValue(), actual, "columns of " + table.getKey());
        }
    }

    @Test
    void everyTableHasTheDocumentedPrimaryKeyInOrder() throws SQLException {
        for (var table : PRIMARY_KEYS.entrySet()) {
            List<String> actual = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement("SELECT k.column_name "
                    + "FROM information_schema.table_constraints c "
                    + "JOIN information_schema.key_column_usage k "
                    + "  ON k.constraint_name = c.constraint_name AND k.table_schema = c.table_schema "
                    + "WHERE c.table_schema = 'public' AND c.table_name = ? AND c.constraint_type = 'PRIMARY KEY' "
                    + "ORDER BY k.ordinal_position")) {
                ps.setString(1, table.getKey());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        actual.add(rs.getString(1));
                    }
                }
            }
            assertEquals(table.getValue(), actual, "primary key of " + table.getKey());
        }
    }

    @Test
    void theDataModelDeclaresNoForeignKeysOrUniqueConstraintsSoNoneAreInvented() throws SQLException {
        try (Statement s = conn.createStatement();
                ResultSet rs = s.executeQuery("SELECT table_name, constraint_type FROM information_schema.table_constraints "
                        + "WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history' "
                        + "AND constraint_type IN ('FOREIGN KEY', 'UNIQUE')")) {
            List<String> unexpected = new ArrayList<>();
            while (rs.next()) {
                unexpected.add(rs.getString(1) + ":" + rs.getString(2));
            }
            assertEquals(List.of(), unexpected);
        }
    }

    @Test
    void theIndexSetIsExactlyThePrimaryKeysPlusTheThreeDocumentedIndexes() throws SQLException {
        Map<String, String> actual = indexDefinitions();

        Set<String> expectedNames = new TreeSet<>(Set.of(
                "shards_pkey",
                "workflow_executions_pkey",
                "history_events_pkey",
                "transfer_tasks_pkey",
                "timer_tasks_pkey",
                "activity_state_pkey",
                "ux_exec_running",
                "ux_exec_request",
                "ix_timer_fire"));
        assertEquals(expectedNames, actual.keySet());
    }

    @Test
    void theRunningRunIndexIsUniqueAndPartialOnStateZero() throws SQLException {
        assertEquals(
                "CREATE UNIQUE INDEX ux_exec_running ON public.workflow_executions "
                        + "USING btree (shard_id, workflow_id) WHERE (state = 0)",
                indexDefinitions().get("ux_exec_running"));
    }

    @Test
    void theIdempotentStartIndexIsUniqueAndPartialOnNonNullRequestId() throws SQLException {
        assertEquals(
                "CREATE UNIQUE INDEX ux_exec_request ON public.workflow_executions "
                        + "USING btree (shard_id, start_request_id) WHERE (start_request_id IS NOT NULL)",
                indexDefinitions().get("ux_exec_request"));
    }

    @Test
    void theTimerFireIndexIsAPlainNonUniqueIndexOnShardAndFireTime() throws SQLException {
        assertEquals(
                "CREATE INDEX ix_timer_fire ON public.timer_tasks USING btree (shard_id, fire_at)",
                indexDefinitions().get("ix_timer_fire"));
    }

    private static Map<String, String> indexDefinitions() throws SQLException {
        Map<String, String> defs = new TreeMap<>();
        try (Statement s = conn.createStatement();
                ResultSet rs = s.executeQuery("SELECT indexname, indexdef FROM pg_indexes "
                        + "WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history'")) {
            while (rs.next()) {
                defs.put(rs.getString(1), rs.getString(2));
            }
        }
        return defs;
    }

    // ------------------------------------------------- the partial indexes actually bite

    private static final int RUNNING = 0;
    private static final int COMPLETED = 1;

    private static void insertExecution(int shard, String workflowId, int state, String startRequestId)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO workflow_executions "
                + "(shard_id, workflow_id, run_id, workflow_type, task_queue, state, next_event_id, "
                + "last_event_time, start_request_id) VALUES (?, ?, ?, 'placeOrder', 'orders', ?, 3, now(), ?)")) {
            ps.setInt(1, shard);
            ps.setString(2, workflowId);
            ps.setObject(3, UUID.randomUUID());
            ps.setInt(4, state);
            ps.setString(5, startRequestId);
            ps.executeUpdate();
        }
    }

    private static void assertUniqueViolation(String indexName, SqlAction action) {
        SQLException e = assertThrows(SQLException.class, action::run);
        assertEquals("23505", e.getSQLState(), e.getMessage());
        assertTrue(e.getMessage().contains(indexName), "expected violation of " + indexName + " but got: " + e.getMessage());
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws SQLException;
    }

    /** Needs the table to exist, so it cleans up in its own setup rather than for every test. */
    @Nested
    class PartialIndexesEnforceTheirRules {

        @BeforeEach
        void emptyExecutions() throws SQLException {
            try (Statement s = conn.createStatement()) {
                s.execute("TRUNCATE workflow_executions");
            }
        }

        @Test
        void twoRunningRunsOfTheSameWorkflowIdAreRejectedByTheDatabase() throws SQLException {
            insertExecution(0, "order-1", RUNNING, null);

            assertUniqueViolation("ux_exec_running", () -> insertExecution(0, "order-1", RUNNING, null));
        }

        @Test
        void closedRunsOfOneWorkflowIdPileUpFreelyBesideOneRunningRun() throws SQLException {
            insertExecution(0, "order-1", COMPLETED, null);
            insertExecution(0, "order-1", COMPLETED, null);
            insertExecution(0, "order-1", RUNNING, null);

            try (Statement s = conn.createStatement();
                    ResultSet rs = s.executeQuery("SELECT count(*) FROM workflow_executions WHERE workflow_id = 'order-1'")) {
                rs.next();
                assertEquals(3, rs.getInt(1));
            }
        }

        @Test
        void theSameWorkflowIdMayRunOnDifferentShards() throws SQLException {
            insertExecution(0, "order-1", RUNNING, null);

            insertExecution(1, "order-1", RUNNING, null);
        }

        @Test
        void aRepeatedStartRequestIdInOneShardIsRejectedEvenForADifferentWorkflowId() throws SQLException {
            insertExecution(0, "order-1", RUNNING, "req-1");

            assertUniqueViolation("ux_exec_request", () -> insertExecution(0, "order-2", RUNNING, "req-1"));
        }

        @Test
        void manyExecutionsWithoutAStartRequestIdAreAllowed() throws SQLException {
            insertExecution(0, "order-1", COMPLETED, null);
            insertExecution(0, "order-2", COMPLETED, null);
            insertExecution(0, "order-3", COMPLETED, null);
        }

        @Test
        void theSameStartRequestIdIsAllowedOnDifferentShards() throws SQLException {
            insertExecution(0, "order-1", RUNNING, "req-1");

            insertExecution(1, "order-1", RUNNING, "req-1");
        }
    }
}
