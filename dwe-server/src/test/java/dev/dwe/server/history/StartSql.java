package dev.dwe.server.history;

import com.fasterxml.jackson.core.JsonProcessingException;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import dev.dwe.server.shard.ShardContext;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/** The statements the deliberately wrong start paths share. Only their fence differs. */
final class StartSql {

    private StartSql() {}

    static void insertExecution(Connection c, ShardContext shard, StartWorkflowRequest r, UUID runId, Instant now)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO workflow_executions (shard_id, workflow_id, run_id,"
                + " workflow_type, task_queue, state, next_event_id, last_event_time, start_request_id)"
                + " VALUES (?, ?, ?, ?, ?, 0, 3, ?, ?)")) {
            ps.setInt(1, shard.shardId());
            ps.setString(2, r.workflowId());
            ps.setObject(3, runId);
            ps.setString(4, r.workflowType());
            ps.setString(5, r.taskQueue());
            ps.setTimestamp(6, Timestamp.from(now));
            ps.setString(7, r.requestId());
            ps.executeUpdate();
        }
    }

    static void appendStartEventsAndTask(
            Connection c, ShardContext shard, StartWorkflowRequest r, UUID runId, Instant now) throws Exception {
        insertEvent(c, shard, r, runId, now, new Event.WorkflowExecutionStarted(
                1, now, r.workflowType(), r.taskQueue(), r.input(), r.runTimeout()));
        insertEvent(c, shard, r, runId, now, new Event.WorkflowTaskScheduled(2, now, r.taskQueue()));
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO transfer_tasks (shard_id, task_id, kind,"
                + " workflow_id, run_id, scheduled_event_id, task_queue) VALUES (?, ?, 0, ?, ?, 2, ?)")) {
            ps.setInt(1, shard.shardId());
            ps.setLong(2, shard.taskIds().next());
            ps.setString(3, r.workflowId());
            ps.setObject(4, runId);
            ps.setString(5, r.taskQueue());
            ps.executeUpdate();
        }
    }

    private static void insertEvent(
            Connection c, ShardContext shard, StartWorkflowRequest r, UUID runId, Instant now, Event event)
            throws SQLException, JsonProcessingException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO history_events (shard_id, workflow_id, run_id,"
                + " event_id, event_type, event_time, payload) VALUES (?, ?, ?, ?, ?, ?, ?::jsonb)")) {
            ps.setInt(1, shard.shardId());
            ps.setString(2, r.workflowId());
            ps.setObject(3, runId);
            ps.setLong(4, event.eventId());
            ps.setShort(5, event.type().code());
            ps.setTimestamp(6, Timestamp.from(now));
            ps.setString(7, DweJson.mapper().writeValueAsString(event));
            ps.executeUpdate();
        }
    }
}
