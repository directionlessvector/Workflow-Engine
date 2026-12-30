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

    public record TimerRow(int shardId, long taskId, Instant fireAt, String workflowId, UUID runId, int kind) {}

    public static Snapshot load(DataSource ds) {
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        List<RunRow> runs = jdbc.query(
                "SELECT shard_id, workflow_id, run_id, state FROM workflow_executions ORDER BY shard_id, workflow_id, run_id",
                (rs, i) -> new RunRow(rs.getInt(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getInt(4)));
        Map<UUID, List<Event>> history = new LinkedHashMap<>();
        jdbc.query("SELECT run_id, payload::text FROM history_events ORDER BY shard_id, workflow_id, run_id, event_id", rs -> {
            try {
                history.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
                        .add(DweJson.mapper().readValue(rs.getString(2), Event.class));
            } catch (java.io.IOException e) {
                throw new IllegalStateException("unreadable history payload", e);
            }
        });
        List<TransferRow> transfers = jdbc.query(
                "SELECT shard_id, task_id, kind, workflow_id, run_id, scheduled_event_id FROM transfer_tasks ORDER BY shard_id, task_id",
                (rs, i) -> new TransferRow(rs.getInt(1), rs.getLong(2), rs.getInt(3), rs.getString(4),
                        rs.getObject(5, UUID.class), (Long) rs.getObject(6)));
        List<TimerRow> timers = jdbc.query(
                "SELECT shard_id, task_id, fire_at, workflow_id, run_id, kind FROM timer_tasks ORDER BY shard_id, task_id",
                (rs, i) -> new TimerRow(rs.getInt(1), rs.getLong(2), rs.getTimestamp(3).toInstant(), rs.getString(4),
                        rs.getObject(5, UUID.class), rs.getInt(6)));
        return new Snapshot(runs, history, transfers, timers);
    }

    public List<Event> eventsOf(UUID runId) {
        return history.getOrDefault(runId, List.of());
    }
}
