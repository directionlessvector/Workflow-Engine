package dev.dwe.server.history;

import com.fasterxml.jackson.core.JsonProcessingException;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import dev.dwe.server.DatabaseException;
import dev.dwe.server.shard.ShardContext;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;

/**
 * Every history write lives here, one transaction each, in the order fixed by ADR-013:
 * (a) fence with {@code FOR SHARE}, (b) the execution row, (c) events and the transfer task.
 * The raw JDBC is deliberate: the order of statements and the transaction boundary are the point.
 */
public final class HistoryStore {

    private static final String UNIQUE_VIOLATION = "23505";

    private final DataSource dataSource;

    public HistoryStore(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * Starts a run: fence, INSERT the execution row, append events 1 and 2 and the workflow
     * transfer task. A repeated request id returns the existing run.
     *
     * @throws FencedException this owner no longer holds the shard
     * @throws AlreadyRunningException another run of the workflow id is live
     */
    public StartResult start(ShardContext shard, StartWorkflowRequest request, UUID runId, Instant now) {
        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                fence(c, shard);
                insertExecution(c, shard, request, runId, now);
                appendEvent(c, shard, request.workflowId(), runId, new Event.WorkflowExecutionStarted(
                        1, now, request.workflowType(), request.taskQueue(), request.input(), request.runTimeout()));
                appendEvent(c, shard, request.workflowId(), runId,
                        new Event.WorkflowTaskScheduled(2, now, request.taskQueue()));
                insertWorkflowTransferTask(c, shard, request, runId, 2);
                c.commit();
                return new StartResult(runId, true);
            } catch (SQLException e) {
                c.rollback();
                if (UNIQUE_VIOLATION.equals(e.getSQLState())) {
                    return existingRunOrAlreadyRunning(shard, request);
                }
                throw e;
            } catch (RuntimeException | JsonProcessingException e) {
                c.rollback();
                if (e instanceof RuntimeException re) {
                    throw re;
                }
                throw new IllegalStateException("event is not serializable", e);
            }
        } catch (SQLException e) {
            throw new DatabaseException("start failed", e);
        }
    }

    /** Step (a): share-lock the shard row until commit and compare the token. */
    private static void fence(Connection c, ShardContext shard) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT range_id FROM shards WHERE shard_id = ? FOR SHARE")) {
            ps.setInt(1, shard.shardId());
            try (ResultSet rs = ps.executeQuery()) {
                Long current = rs.next() ? rs.getLong(1) : null;
                if (current == null || current != shard.rangeId()) {
                    throw new FencedException(shard.shardId(), shard.rangeId(), current);
                }
            }
        }
    }

    private static void insertExecution(Connection c, ShardContext shard, StartWorkflowRequest r, UUID runId, Instant now)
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

    private static void appendEvent(Connection c, ShardContext shard, String workflowId, UUID runId, Event event)
            throws SQLException, JsonProcessingException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO history_events (shard_id, workflow_id, run_id,"
                + " event_id, event_type, event_time, payload) VALUES (?, ?, ?, ?, ?, ?, ?::jsonb)")) {
            ps.setInt(1, shard.shardId());
            ps.setString(2, workflowId);
            ps.setObject(3, runId);
            ps.setLong(4, event.eventId());
            ps.setShort(5, event.type().code());
            ps.setTimestamp(6, Timestamp.from(event.eventTime()));
            ps.setString(7, DweJson.mapper().writeValueAsString(event));
            ps.executeUpdate();
        }
    }

    private static void insertWorkflowTransferTask(
            Connection c, ShardContext shard, StartWorkflowRequest r, UUID runId, long scheduledEventId)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO transfer_tasks (shard_id, task_id, kind,"
                + " workflow_id, run_id, scheduled_event_id, task_queue) VALUES (?, ?, 0, ?, ?, ?, ?)")) {
            ps.setInt(1, shard.shardId());
            ps.setLong(2, shard.taskIds().next());
            ps.setString(3, r.workflowId());
            ps.setObject(4, runId);
            ps.setLong(5, scheduledEventId);
            ps.setString(6, r.taskQueue());
            ps.executeUpdate();
        }
    }

    /**
     * After a 23505 and a rollback: decide by looking, never by the violated constraint's name. A
     * retry of a still-running start violates both indexes and Postgres may report either.
     */
    private StartResult existingRunOrAlreadyRunning(ShardContext shard, StartWorkflowRequest request)
            throws SQLException {
        if (request.requestId() != null) {
            try (Connection c = dataSource.getConnection();
                    PreparedStatement ps = c.prepareStatement(
                            "SELECT run_id FROM workflow_executions WHERE shard_id = ? AND start_request_id = ?")) {
                ps.setInt(1, shard.shardId());
                ps.setString(2, request.requestId());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return new StartResult(rs.getObject(1, UUID.class), false);
                    }
                }
            }
        }
        throw new AlreadyRunningException(request.workflowId());
    }
}
