package dev.dwe.sim.check;

import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/** The database as the checkers see it: rows and parsed histories. The checkers are pure functions of this. */
public record Snapshot(
        List<RunRow> runs, Map<UUID, List<Event>> history, List<TransferRow> transfers, List<TimerRow> timers) {

    public static final int RUNNING = 0;

    public record RunRow(int shardId, String workflowId, UUID runId, int state) {}

    public record TransferRow(int shardId, long taskId, int kind, String workflowId, UUID runId, Long scheduledEventId) {}

    /** {@code startedEventId}: for an activity timer, the activity's scheduled event id; for a user timer, its TimerStarted event id. {@code attempt}: the attempt the timer concerns. */
    public record TimerRow(int shardId, long taskId, Instant fireAt, String workflowId, UUID runId, int kind, Long startedEventId, int attempt) {}

    /** Everything, read as of one instant. */
    public static Snapshot load(DataSource ds) {
        return read(ds, false);
    }

    /** Only the RUNNING runs and their histories (plus the live outbox and timer rows), as of one instant: cheap enough to take mid-run. */
    public static Snapshot loadRunning(DataSource ds) {
        return read(ds, true);
    }

    /** One read-only REPEATABLE READ transaction, so the runs, histories, outbox and timers are one consistent point. */
    private static Snapshot read(DataSource ds, boolean runningOnly) {
        var tx = new org.springframework.transaction.support.TransactionTemplate(
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds));
        tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
        tx.setReadOnly(true);
        return tx.execute(status -> readNow(ds, runningOnly));
    }

    private static Snapshot readNow(DataSource ds, boolean runningOnly) {
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        String where = runningOnly ? " WHERE state = 0" : "";
        List<RunRow> runs = jdbc.query(
                "SELECT shard_id, workflow_id, run_id, state FROM workflow_executions" + where + " ORDER BY shard_id, workflow_id, run_id",
                (rs, i) -> new RunRow(rs.getInt(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getInt(4)));
        Map<UUID, List<Event>> history = new LinkedHashMap<>();
        String events = runningOnly
                ? "SELECT h.run_id, h.payload::text FROM history_events h JOIN workflow_executions e"
                        + " ON e.shard_id = h.shard_id AND e.workflow_id = h.workflow_id AND e.run_id = h.run_id AND e.state = 0"
                        + " ORDER BY h.shard_id, h.workflow_id, h.run_id, h.event_id"
                : "SELECT run_id, payload::text FROM history_events ORDER BY shard_id, workflow_id, run_id, event_id";
        jdbc.query(events, rs -> {
            try {
                history.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
                        .add(DweJson.mapper().readValue(rs.getString(2), Event.class));
            } catch (java.io.IOException e) {
                throw new IllegalStateException("unreadable history payload", e);
            }
        });
        List<TransferRow> transfers = readTransfers(jdbc);
        List<TimerRow> timers = readTimers(jdbc);
        return new Snapshot(runs, history, transfers, timers);
    }

    private static List<TransferRow> readTransfers(JdbcTemplate jdbc) {
        return jdbc.query(
                "SELECT shard_id, task_id, kind, workflow_id, run_id, scheduled_event_id FROM transfer_tasks ORDER BY shard_id, task_id",
                (rs, i) -> new TransferRow(rs.getInt(1), rs.getLong(2), rs.getInt(3), rs.getString(4),
                        rs.getObject(5, UUID.class), (Long) rs.getObject(6)));
    }

    private static List<TimerRow> readTimers(JdbcTemplate jdbc) {
        return jdbc.query(
                "SELECT shard_id, task_id, fire_at, workflow_id, run_id, kind, started_event_id, attempt FROM timer_tasks ORDER BY shard_id, task_id",
                (rs, i) -> new TimerRow(rs.getInt(1), rs.getLong(2), rs.getTimestamp(3).toInstant(), rs.getString(4),
                        rs.getObject(5, UUID.class), rs.getInt(6), (Long) rs.getObject(7), rs.getInt(8)));
    }

    /**
     * The RUNNING runs as {@link #loadRunning} reads them (S4.1), but each history is parsed once and then only extended:
     * history is append-only, so a cached prefix never changes, and a run whose {@code next_event_id} has not moved since the
     * last sample is not read at all. Closed runs are dropped from the cache. One instance belongs to one run of the driver
     * (a new seed, a new cache); the result equals {@link #loadRunning} read at the same instant. The history lists in a returned snapshot are views over the cache: use a snapshot before the next {@code load()} (the driver does), or copy it.
     */
    public static final class Running {
        private final DataSource ds;
        private final Map<UUID, List<Event>> cache = new java.util.HashMap<>();

        public Running(DataSource ds) {
            this.ds = ds;
        }

        public Snapshot load() {
            var tx = new org.springframework.transaction.support.TransactionTemplate(
                    new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds));
            tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ);
            tx.setReadOnly(true);
            return tx.execute(status -> readNow());
        }

        private Snapshot readNow() {
            JdbcTemplate jdbc = new JdbcTemplate(ds);
            record Row(RunRow run, long nextEventId) {}
            List<Row> rows = jdbc.query(
                    "SELECT shard_id, workflow_id, run_id, state, next_event_id FROM workflow_executions WHERE state = 0"
                            + " ORDER BY shard_id, workflow_id, run_id",
                    (rs, i) -> new Row(new RunRow(rs.getInt(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getInt(4)), rs.getLong(5)));
            cache.keySet().retainAll(rows.stream().map(r -> r.run().runId()).collect(java.util.stream.Collectors.toSet()));
            Map<UUID, List<Event>> history = new LinkedHashMap<>();
            for (Row r : rows) {
                List<Event> events = cache.computeIfAbsent(r.run().runId(), k -> new ArrayList<>());
                long have = events.isEmpty() ? 0 : events.get(events.size() - 1).eventId();
                if (have < r.nextEventId() - 1) {
                    jdbc.query("SELECT payload::text FROM history_events WHERE shard_id = ? AND workflow_id = ? AND run_id = ? AND event_id > ?"
                            + " ORDER BY event_id", rs -> {
                        try {
                            events.add(DweJson.mapper().readValue(rs.getString(1), Event.class));
                        } catch (java.io.IOException e) {
                            throw new IllegalStateException("unreadable history payload", e);
                        }
                    }, r.run().shardId(), r.run().workflowId(), r.run().runId(), have);
                }
                if (!events.isEmpty()) { // a run with no event yet has no entry, as in the full read
                    history.put(r.run().runId(), java.util.Collections.unmodifiableList(events));
                }
            }
            return new Snapshot(rows.stream().map(Row::run).toList(), history, readTransfers(jdbc), readTimers(jdbc));
        }
    }

    public List<Event> eventsOf(UUID runId) {
        return history.getOrDefault(runId, List.of());
    }
}
