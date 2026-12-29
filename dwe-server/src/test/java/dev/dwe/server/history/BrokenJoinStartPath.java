package dev.dwe.server.history;

import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.server.shard.ShardContext;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;

/**
 * The first-draft fence, kept as a negative control: the {@code range_id} check is a join inside
 * the INSERT, which reads the shard row without locking it. A new owner's acquire can commit
 * between that read and this transaction's commit. ADR-013.
 */
final class BrokenJoinStartPath implements StartPath {

    @Override
    public StartResult start(DataSource ds, ShardContext shard, StartWorkflowRequest r, UUID runId, Instant now)
            throws Exception {
        try (Connection c = ds.getConnection()) {
            c.setAutoCommit(false);
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO workflow_executions (shard_id, workflow_id,"
                    + " run_id, workflow_type, task_queue, state, next_event_id, last_event_time, start_request_id)"
                    + " SELECT ?, ?, ?, ?, ?, 0, 3, ?, ? FROM shards WHERE shard_id = ? AND range_id = ?")) {
                ps.setInt(1, shard.shardId());
                ps.setString(2, r.workflowId());
                ps.setObject(3, runId);
                ps.setString(4, r.workflowType());
                ps.setString(5, r.taskQueue());
                ps.setTimestamp(6, Timestamp.from(now));
                ps.setString(7, r.requestId());
                ps.setInt(8, shard.shardId());
                ps.setLong(9, shard.rangeId());
                if (ps.executeUpdate() == 0) {
                    c.rollback();
                    throw new FencedException(shard.shardId(), shard.rangeId(), null);
                }
            }
            StartSql.appendStartEventsAndTask(c, shard, r, runId, now);
            c.commit();
            return new StartResult(runId, true, java.util.List.of());
        }
    }
}
