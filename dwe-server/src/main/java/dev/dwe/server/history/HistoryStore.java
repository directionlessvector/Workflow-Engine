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
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;

/**
 * Every history write lives here, one transaction each, in the order fixed by ADR-013:
 * (a) fence with {@code FOR KEY SHARE} (ADR-023), (b) the execution row, (c) events and the transfer task.
 * The raw JDBC is deliberate: the order of statements and the transaction boundary are the point.
 */
public class HistoryStore { // not final: the sim decorates it to record committed writes (RecordingHistoryStore)

    private static final String UNIQUE_VIOLATION = "23505";

    private final DataSource dataSource;

    /**
     * Told when the fence proves another owner holds a shard, so the server can stop serving it
     * (ADR-025). Set by the one {@code ShardManager}; defaults to nothing.
     */
    private volatile java.util.function.Consumer<ShardContext> fenceListener = s -> {};

    public void onFenced(java.util.function.Consumer<ShardContext> listener) {
        this.fenceListener = listener;
    }

    /**
     * Checked after the in-process lock is taken, so a write queued behind one that was already past
     * the fence is refused once the shard is relinquished, without taking a connection. A write that
     * is already past the fence is not interrupted: its owner held the shard when it fenced.
     */
    private static void rejectIfLost(ShardContext shard) {
        if (shard.lost().get()) {
            throw new dev.dwe.server.shard.ShardNotOwnedException(shard.shardId());
        }
    }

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
        shard.writeLock().lock(); // first of all: before a connection, before the fence (see below)
        try {
            rejectIfLost(shard);
            return startLocked(shard, request, runId, now);
        } finally {
            shard.writeLock().unlock(); // after commit or rollback, which startLocked has completed
        }
    }

    private StartResult startLocked(ShardContext shard, StartWorkflowRequest request, UUID runId, Instant now) {
        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                fence(c, shard);
                insertExecution(c, shard, request, runId, now);
                appendEvent(c, shard, request.workflowId(), runId, new Event.WorkflowExecutionStarted(
                        1, now, request.workflowType(), request.taskQueue(), request.input(), request.runTimeout()));
                appendEvent(c, shard, request.workflowId(), runId,
                        new Event.WorkflowTaskScheduled(2, now, request.taskQueue()));
                TransferTask task = insertWorkflowTransferTask(c, shard, request, runId, 2);
                c.commit();
                return new StartResult(runId, true, List.of(task));
            } catch (SQLException e) {
                c.rollback();
                if (UNIQUE_VIOLATION.equals(e.getSQLState())) {
                    return existingRunOrAlreadyRunning(c, shard, request);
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

    /**
     * Appends events to an existing run: fence, compare-and-set on {@code next_event_id}, then the
     * events, new outbox rows and consumed outbox rows, all in one transaction.
     *
     * <p>Locks are always taken in this order, which keeps them deadlock-free and keeps
     * {@code acquire} live: the in-process shard lock first (before even a connection), then the
     * shard row's key-share lock, then the execution row (the compare-and-set). Because the in-process
     * lock is outermost, at most one write holds the key-share lock at a time. An acquire queued on
     * the shard row is therefore never overtaken by a stream of overlapping {@code FOR KEY SHARE}
     * holders. {@code acquire} and {@code renew} must never be called while holding the in-process
     * lock: they wait for the share lock, whose holder waits for this lock.
     *
     * @throws FencedException this owner no longer holds the shard
     * @throws HistoryConflictException {@code next_event_id} moved, or the run does not exist
     */
    public AppendResult append(ShardContext shard, AppendRequest request) {
        validateDense(request);
        shard.writeLock().lock(); // first of all: before a connection, before the fence (see below)
        try {
            rejectIfLost(shard);
            return appendLocked(shard, request);
        } finally {
            shard.writeLock().unlock();
        }
    }

    private static void validateDense(AppendRequest request) {
        List<Event> events = request.events();
        if (events.isEmpty()) {
            throw new IllegalArgumentException("an append needs at least one event");
        }
        for (int i = 0; i < events.size(); i++) {
            if (events.get(i).eventId() != request.expectedNextEventId() + i) {
                throw new IllegalArgumentException("event ids must be dense from " + request.expectedNextEventId()
                        + ": event " + i + " has id " + events.get(i).eventId());
            }
        }
    }

    private AppendResult appendLocked(ShardContext shard, AppendRequest request) {
        List<Event> events = request.events();
        long nextEventId = request.expectedNextEventId() + events.size();
        Instant lastTime = events.get(events.size() - 1).eventTime();

        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                fence(c, shard);
                StateExtras extras = request.extras();
                try (PreparedStatement ps = c.prepareStatement("UPDATE workflow_executions SET next_event_id = ?,"
                        + " last_event_time = ?, state = COALESCE(?, state), wt_failures = COALESCE(?, wt_failures)"
                        + " WHERE shard_id = ? AND workflow_id = ? AND run_id = ? AND next_event_id = ?"
                        + " AND (?::int IS NULL OR wt_failures = ?::int)")) {
                    ps.setLong(1, nextEventId);
                    ps.setTimestamp(2, Timestamp.from(lastTime));
                    if (request.newState() == null) {
                        ps.setNull(3, java.sql.Types.SMALLINT);
                    } else {
                        ps.setShort(3, request.newState().shortValue());
                    }
                    setNullableInt(ps, 4, extras.newWtFailures());
                    ps.setInt(5, shard.shardId());
                    ps.setString(6, request.workflowId());
                    ps.setObject(7, request.runId());
                    ps.setLong(8, request.expectedNextEventId());
                    setNullableInt(ps, 9, extras.expectedWtFailures());
                    setNullableInt(ps, 10, extras.expectedWtFailures());
                    if (ps.executeUpdate() == 0) {
                        throw new HistoryConflictException(
                                request.workflowId(), request.runId(), request.expectedNextEventId());
                    }
                }
                for (Event event : events) {
                    appendEvent(c, shard, request.workflowId(), request.runId(), event);
                }
                List<TransferTask> created = new java.util.ArrayList<>();
                for (NewTransferTask t : request.newTasks()) {
                    created.add(insertTransferTask(c, shard, request.workflowId(), request.runId(), t));
                }
                for (long consumed : request.consumedTaskIds()) {
                    try (PreparedStatement ps = c.prepareStatement(
                            "DELETE FROM transfer_tasks WHERE shard_id = ? AND task_id = ?")) {
                        ps.setInt(1, shard.shardId());
                        ps.setLong(2, consumed);
                        ps.executeUpdate();
                    }
                }
                List<TimerTask> timers = applyExtras(c, shard, request.workflowId(), request.runId(), extras);
                c.commit();
                return new AppendResult(nextEventId, created, timers);
            } catch (SQLException | RuntimeException | JsonProcessingException e) {
                c.rollback();
                if (e instanceof RuntimeException re) {
                    throw re;
                }
                if (e instanceof SQLException se) {
                    throw se;
                }
                throw new IllegalStateException("event is not serializable", e);
            }
        } catch (SQLException e) {
            throw new DatabaseException("append failed", e);
        }
    }

    /**
     * A fenced write that appends no history (ADR-018): same order of locks as {@link #append}. If
     * {@code expectedNextEventId} is set the execution row is compared and set first; the activity
     * and timer rows named in the extras are compared and set after it.
     *
     * @throws FencedException this owner no longer holds the shard
     * @throws HistoryConflictException the execution row moved
     * @throws ActivityConflictException an activity row was not at the expected (state, attempt)
     * @throws TimerGoneException a timer to consume was already consumed
     */
    public ChangeResult change(ShardContext shard, StateChange change) {
        shard.writeLock().lock();
        try {
            rejectIfLost(shard);
            return changeLocked(shard, change);
        } finally {
            shard.writeLock().unlock();
        }
    }

    private ChangeResult changeLocked(ShardContext shard, StateChange change) {
        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                fence(c, shard);
                StateExtras extras = change.extras();
                if (change.expectedNextEventId() != null) {
                    try (PreparedStatement ps = c.prepareStatement("UPDATE workflow_executions SET"
                            + " wt_failures = COALESCE(?, wt_failures) WHERE shard_id = ? AND workflow_id = ?"
                            + " AND run_id = ? AND next_event_id = ? AND (?::int IS NULL OR wt_failures = ?::int)")) {
                        setNullableInt(ps, 1, extras.newWtFailures());
                        ps.setInt(2, shard.shardId());
                        ps.setString(3, change.workflowId());
                        ps.setObject(4, change.runId());
                        ps.setLong(5, change.expectedNextEventId());
                        setNullableInt(ps, 6, extras.expectedWtFailures());
                        setNullableInt(ps, 7, extras.expectedWtFailures());
                        if (ps.executeUpdate() == 0) {
                            throw new HistoryConflictException(change.workflowId(), change.runId(), change.expectedNextEventId());
                        }
                    }
                }
                List<TransferTask> created = new java.util.ArrayList<>();
                for (NewTransferTask t : change.newTasks()) {
                    created.add(insertTransferTask(c, shard, change.workflowId(), change.runId(), t));
                }
                for (long consumed : change.consumedTaskIds()) {
                    try (PreparedStatement ps = c.prepareStatement(
                            "DELETE FROM transfer_tasks WHERE shard_id = ? AND task_id = ?")) {
                        ps.setInt(1, shard.shardId());
                        ps.setLong(2, consumed);
                        ps.executeUpdate();
                    }
                }
                List<TimerTask> timers = applyExtras(c, shard, change.workflowId(), change.runId(), extras);
                c.commit();
                return new ChangeResult(created, timers);
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                if (e instanceof RuntimeException re) {
                    throw re;
                }
                throw (SQLException) e;
            }
        } catch (SQLException e) {
            throw new DatabaseException("state change failed", e);
        }
    }

    /**
     * Activity rows, then timers. The order matters for deadlock-freedom: the execution row (if
     * touched) was locked before this, the activity row comes before any timer row, in every writer.
     */
    private static List<TimerTask> applyExtras(
            Connection c, ShardContext shard, String workflowId, UUID runId, StateExtras extras) throws SQLException {
        for (NewActivity a : extras.newActivities()) {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO activity_state (shard_id, workflow_id, run_id,"
                    + " scheduled_event_id, attempt, idempotency_key, state) VALUES (?, ?, ?, ?, 1, ?, 0)")) {
                ps.setInt(1, shard.shardId());
                ps.setString(2, workflowId);
                ps.setObject(3, runId);
                ps.setLong(4, a.scheduledEventId());
                ps.setString(5, dev.dwe.common.IdempotencyKey.of(runId, a.scheduledEventId()));
                ps.executeUpdate();
            }
        }
        for (ActivityTransition t : extras.transitions()) {
            try (PreparedStatement ps = c.prepareStatement("UPDATE activity_state SET state = ?, attempt = ?,"
                    + " started_at = COALESCE(?, started_at), worker_id = COALESCE(?, worker_id)"
                    + " WHERE shard_id = ? AND workflow_id = ? AND run_id = ? AND scheduled_event_id = ?"
                    + " AND state = ? AND attempt = ?")) {
                ps.setInt(1, t.toState());
                ps.setInt(2, t.toAttempt());
                ps.setTimestamp(3, t.startedAt() == null ? null : Timestamp.from(t.startedAt()));
                ps.setString(4, t.workerId());
                ps.setInt(5, shard.shardId());
                ps.setString(6, workflowId);
                ps.setObject(7, runId);
                ps.setLong(8, t.scheduledEventId());
                ps.setInt(9, t.fromState());
                ps.setInt(10, t.fromAttempt());
                if (ps.executeUpdate() == 0) {
                    throw new ActivityConflictException(t.scheduledEventId(), t.fromState(), t.fromAttempt());
                }
            }
        }
        List<TimerTask> created = new java.util.ArrayList<>();
        for (NewTimer t : extras.newTimers()) {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO timer_tasks (shard_id, task_id, fire_at,"
                    + " workflow_id, run_id, kind, started_event_id, attempt) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
                long taskId = shard.taskIds().next();
                ps.setInt(1, shard.shardId());
                ps.setLong(2, taskId);
                ps.setTimestamp(3, Timestamp.from(t.fireAt()));
                ps.setString(4, workflowId);
                ps.setObject(5, runId);
                ps.setShort(6, (short) t.kind());
                ps.setLong(7, t.startedEventId());
                ps.setInt(8, t.attempt());
                ps.executeUpdate();
                created.add(new TimerTask(shard.shardId(), taskId, t.fireAt(), workflowId, runId, t.kind(), t.startedEventId(), t.attempt()));
            }
        }
        for (TimerSelector s : extras.cancelTimers()) {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM timer_tasks WHERE shard_id = ? AND workflow_id = ?"
                    + " AND run_id = ? AND kind = ? AND started_event_id = ?")) {
                ps.setInt(1, shard.shardId());
                ps.setString(2, workflowId);
                ps.setObject(3, runId);
                ps.setShort(4, (short) s.kind());
                ps.setLong(5, s.startedEventId());
                ps.executeUpdate();
            }
        }
        for (long scheduledEventId : extras.cancelActivityTransfers()) {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM transfer_tasks WHERE shard_id = ? AND workflow_id = ?"
                    + " AND run_id = ? AND kind = 1 AND scheduled_event_id = ?")) {
                ps.setInt(1, shard.shardId());
                ps.setString(2, workflowId);
                ps.setObject(3, runId);
                ps.setLong(4, scheduledEventId);
                ps.executeUpdate();
            }
        }
        for (long id : extras.consumedTimerIds()) {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM timer_tasks WHERE shard_id = ? AND task_id = ?")) {
                ps.setInt(1, shard.shardId());
                ps.setLong(2, id);
                if (ps.executeUpdate() == 0) {
                    throw new TimerGoneException(id);
                }
            }
        }
        return created;
    }

    private static void setNullableInt(PreparedStatement ps, int index, Integer value) throws SQLException {
        if (value == null) {
            ps.setNull(index, java.sql.Types.INTEGER);
        } else {
            ps.setInt(index, value);
        }
    }

    public Optional<ActivityRow> loadActivity(int shardId, String workflowId, UUID runId, long scheduledEventId) {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("SELECT attempt, state, idempotency_key, started_at, worker_id"
                        + " FROM activity_state WHERE shard_id = ? AND workflow_id = ? AND run_id = ? AND scheduled_event_id = ?")) {
            ps.setInt(1, shardId);
            ps.setString(2, workflowId);
            ps.setObject(3, runId);
            ps.setLong(4, scheduledEventId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                Timestamp started = rs.getTimestamp(4);
                return Optional.of(new ActivityRow(scheduledEventId, rs.getInt(1), rs.getInt(2), rs.getString(3),
                        started == null ? null : started.toInstant(), rs.getString(5)));
            }
        } catch (SQLException e) {
            throw new DatabaseException("load activity failed", e);
        }
    }

    /** Every timer row of the shard, earliest first. The processor is rebuilt from these at startup. */
    public List<TimerTask> loadTimers(int shardId) {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("SELECT task_id, fire_at, workflow_id, run_id, kind,"
                        + " started_event_id, attempt FROM timer_tasks WHERE shard_id = ? ORDER BY fire_at, task_id")) {
            ps.setInt(1, shardId);
            List<TimerTask> timers = new java.util.ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    timers.add(new TimerTask(shardId, rs.getLong(1), rs.getTimestamp(2).toInstant(), rs.getString(3),
                            rs.getObject(4, UUID.class), rs.getInt(5), rs.getLong(6), rs.getInt(7)));
                }
            }
            return timers;
        } catch (SQLException e) {
            throw new DatabaseException("load timers failed", e);
        }
    }

    /** The rescan's read (ADR-031): timer rows due by {@code cutoff}, after {@code after} in (fire_at, task_id) order, at most {@code limit}; uses ix_timer_fire. */
    public static final String TIMERS_DUE_SQL = "SELECT task_id, fire_at, workflow_id, run_id, kind, started_event_id, attempt"
            + " FROM timer_tasks WHERE shard_id = ? AND fire_at <= ? AND (fire_at, task_id) > (?, ?)"
            + " ORDER BY fire_at, task_id LIMIT ?";

    /**
     * Timer rows with {@code fire_at <= cutoff}, oldest first, strictly after {@code after} (null: from the start), at most {@code limit}.
     * {@code cutoff} comes from the caller's clock, never the database's; a read, no fence, no write.
     */
    public List<TimerTask> loadTimersDueBy(int shardId, Instant cutoff, TimerTask after, int limit) {
        Instant afterAt = after == null ? Instant.EPOCH : after.fireAt();
        long afterId = after == null ? Long.MIN_VALUE : after.taskId();
        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(TIMERS_DUE_SQL)) {
            ps.setInt(1, shardId);
            ps.setTimestamp(2, Timestamp.from(cutoff));
            ps.setTimestamp(3, Timestamp.from(afterAt));
            ps.setLong(4, afterId);
            ps.setInt(5, limit);
            List<TimerTask> timers = new java.util.ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    timers.add(new TimerTask(shardId, rs.getLong(1), rs.getTimestamp(2).toInstant(), rs.getString(3),
                            rs.getObject(4, UUID.class), rs.getInt(5), rs.getLong(6), rs.getInt(7)));
                }
            }
            return timers;
        } catch (SQLException e) {
            throw new DatabaseException("load due timers failed", e);
        }
    }

    /** One event by id, for handlers that need what a starting event said (a timer's id). */
    public Optional<Event> readEvent(int shardId, String workflowId, UUID runId, long eventId) {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("SELECT payload::text FROM history_events"
                        + " WHERE shard_id = ? AND workflow_id = ? AND run_id = ? AND event_id = ?")) {
            ps.setInt(1, shardId);
            ps.setString(2, workflowId);
            ps.setObject(3, runId);
            ps.setLong(4, eventId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                        ? Optional.of(DweJson.mapper().readValue(rs.getString(1), Event.class))
                        : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DatabaseException("read event failed", e);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("stored event is not readable", e);
        }
    }

    /**
     * The latest workflow task of the run. Only Scheduled, Started and Completed events are looked at, in
     * order, so at most the three newest can matter: Completed and Started (if any) follow the Scheduled one.
     */
    public WorkflowTaskStatus workflowTaskStatus(int shardId, String workflowId, UUID runId) {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("SELECT event_id, event_type FROM history_events"
                        + " WHERE shard_id = ? AND workflow_id = ? AND run_id = ? AND event_type IN (?, ?, ?)"
                        + " ORDER BY event_id DESC LIMIT 3")) {
            ps.setInt(1, shardId);
            ps.setString(2, workflowId);
            ps.setObject(3, runId);
            ps.setShort(4, dev.dwe.common.event.EventType.WORKFLOW_TASK_SCHEDULED.code());
            ps.setShort(5, dev.dwe.common.event.EventType.WORKFLOW_TASK_STARTED.code());
            ps.setShort(6, dev.dwe.common.event.EventType.WORKFLOW_TASK_COMPLETED.code());
            long scheduled = -1;
            long started = -1;
            boolean completed = false;
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    short type = rs.getShort(2);
                    if (type == dev.dwe.common.event.EventType.WORKFLOW_TASK_SCHEDULED.code()) {
                        scheduled = rs.getLong(1);
                        break;
                    } else if (type == dev.dwe.common.event.EventType.WORKFLOW_TASK_STARTED.code()) {
                        started = rs.getLong(1);
                    } else {
                        completed = true;
                    }
                }
            }
            return new WorkflowTaskStatus(scheduled, started, completed);
        } catch (SQLException e) {
            throw new DatabaseException("load workflow task status failed", e);
        }
    }

    public Optional<ExecutionState> loadExecution(int shardId, String workflowId, UUID runId) {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("SELECT workflow_type, task_queue, state, next_event_id, wt_failures, last_event_time"
                        + " FROM workflow_executions WHERE shard_id = ? AND workflow_id = ? AND run_id = ?")) {
            ps.setInt(1, shardId);
            ps.setString(2, workflowId);
            ps.setObject(3, runId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                        ? Optional.of(new ExecutionState(shardId, workflowId, runId, rs.getString(1), rs.getString(2),
                                rs.getInt(3), rs.getLong(4), rs.getInt(5), rs.getTimestamp(6).toInstant()))
                        : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DatabaseException("load execution failed", e);
        }
    }

    /** Every outbox row of the shard, oldest first. Matching is rebuilt from these at startup. */
    public List<TransferTask> loadTransferTasks(int shardId) {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("SELECT task_id, kind, workflow_id, run_id,"
                        + " scheduled_event_id, task_queue FROM transfer_tasks WHERE shard_id = ? ORDER BY task_id")) {
            ps.setInt(1, shardId);
            List<TransferTask> tasks = new java.util.ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    tasks.add(new TransferTask(shardId, rs.getLong(1), rs.getInt(2), rs.getString(3),
                            rs.getObject(4, UUID.class), rs.getLong(5), rs.getString(6)));
                }
            }
            return tasks;
        } catch (SQLException e) {
            throw new DatabaseException("load transfer tasks failed", e);
        }
    }

    /**
     * The shard's remaining outbox rows created more than {@code age} ago, oldest first (the transfer scan). The age is
     * measured by the database's clock, the one that stamped {@code created_at}, so a push that is about to happen is not raced.
     */
    public List<TransferTask> loadTransferTasksOlderThan(int shardId, java.time.Duration age) {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("SELECT task_id, kind, workflow_id, run_id,"
                        + " scheduled_event_id, task_queue FROM transfer_tasks WHERE shard_id = ?"
                        + " AND created_at <= now() - make_interval(secs => ?) ORDER BY task_id")) {
            ps.setInt(1, shardId);
            ps.setDouble(2, age.toNanos() / 1e9);
            List<TransferTask> tasks = new java.util.ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    tasks.add(new TransferTask(shardId, rs.getLong(1), rs.getInt(2), rs.getString(3),
                            rs.getObject(4, UUID.class), rs.getLong(5), rs.getString(6)));
                }
            }
            return tasks;
        } catch (SQLException e) {
            throw new DatabaseException("scan transfer tasks failed", e);
        }
    }

    public List<Event> readHistory(int shardId, String workflowId, UUID runId) {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("SELECT payload::text FROM history_events"
                        + " WHERE shard_id = ? AND workflow_id = ? AND run_id = ? ORDER BY event_id")) {
            ps.setInt(1, shardId);
            ps.setString(2, workflowId);
            ps.setObject(3, runId);
            List<Event> events = new java.util.ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    events.add(DweJson.mapper().readValue(rs.getString(1), Event.class));
                }
            }
            return events;
        } catch (SQLException e) {
            throw new DatabaseException("read history failed", e);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("stored event is not readable", e);
        }
    }

    /**
     * Step (a): key-share-lock the shard row until commit and compare the token (ADR-023). {@code FOR KEY
     * SHARE} conflicts with the {@code FOR UPDATE} an acquire takes, so an acquire still waits for every
     * open write and a later fence waits for an uncommitted acquire; it does not conflict with the plain
     * {@code UPDATE} of a lease renewal, which therefore never waits for a write.
     */
    private void fence(Connection c, ShardContext shard) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT range_id FROM shards WHERE shard_id = ? FOR KEY SHARE")) {
            ps.setInt(1, shard.shardId());
            try (ResultSet rs = ps.executeQuery()) {
                Long current = rs.next() ? rs.getLong(1) : null;
                if (current == null || current != shard.rangeId()) {
                    FencedException fenced = new FencedException(shard.shardId(), shard.rangeId(), current);
                    fenceListener.accept(shard);
                    throw fenced;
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

    private static TransferTask insertWorkflowTransferTask(
            Connection c, ShardContext shard, StartWorkflowRequest r, UUID runId, long scheduledEventId)
            throws SQLException {
        return insertTransferTask(c, shard, r.workflowId(), runId,
                new NewTransferTask(TransferTask.WORKFLOW, scheduledEventId, r.taskQueue()));
    }

    private static TransferTask insertTransferTask(
            Connection c, ShardContext shard, String workflowId, UUID runId, NewTransferTask t) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO transfer_tasks (shard_id, task_id, kind,"
                + " workflow_id, run_id, scheduled_event_id, task_queue) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            long taskId = shard.taskIds().next();
            ps.setInt(1, shard.shardId());
            ps.setLong(2, taskId);
            ps.setShort(3, (short) t.kind());
            ps.setString(4, workflowId);
            ps.setObject(5, runId);
            ps.setLong(6, t.scheduledEventId());
            ps.setString(7, t.taskQueue());
            ps.executeUpdate();
            return new TransferTask(
                    shard.shardId(), taskId, t.kind(), workflowId, runId, t.scheduledEventId(), t.taskQueue());
        }
    }

    /**
     * After a 23505 and a rollback, on the same connection (a second one would be opened while this
     * one is still held): decide by looking, never by the violated constraint's name. A retry of a
     * still-running start violates both indexes and Postgres may report either.
     *
     * <p>Request ids are unique per shard, not per workflow, so a hit for a different workflow id
     * is an error: returning that run would hand the caller someone else's workflow.
     */
    private static StartResult existingRunOrAlreadyRunning(Connection c, ShardContext shard, StartWorkflowRequest request)
            throws SQLException {
        if (request.requestId() != null) {
            try (PreparedStatement ps = c.prepareStatement("SELECT run_id, workflow_id FROM workflow_executions"
                    + " WHERE shard_id = ? AND start_request_id = ?")) {
                ps.setInt(1, shard.shardId());
                ps.setString(2, request.requestId());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        if (!rs.getString(2).equals(request.workflowId())) {
                            throw new RequestIdConflictException(request.requestId(), rs.getString(2), request.workflowId());
                        }
                        return new StartResult(rs.getObject(1, UUID.class), false, List.of());
                    }
                }
            } finally {
                c.rollback(); // end the read-only transaction so the connection returns clean
            }
        }
        throw new AlreadyRunningException(request.workflowId());
    }
}
