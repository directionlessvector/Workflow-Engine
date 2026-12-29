package dev.dwe.server.history;

import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.server.shard.ShardContext;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;

/**
 * A negative control: the right statement in the wrong place. {@code FOR SHARE} runs in
 * autocommit mode, so its lock is released as the statement ends and fences nothing; the write
 * then runs in its own transaction.
 */
final class AutocommitStartPath implements StartPath {

    @Override
    public StartResult start(DataSource ds, ShardContext shard, StartWorkflowRequest r, UUID runId, Instant now)
            throws Exception {
        try (Connection c = ds.getConnection()) {
            c.setAutoCommit(true);
            try (Statement s = c.createStatement();
                    ResultSet rs = s.executeQuery(
                            "SELECT range_id FROM shards WHERE shard_id = " + shard.shardId() + " FOR SHARE")) {
                if (!rs.next() || rs.getLong(1) != shard.rangeId()) {
                    throw new FencedException(shard.shardId(), shard.rangeId(), null);
                }
            }
            c.setAutoCommit(false);
            StartSql.insertExecution(c, shard, r, runId, now);
            StartSql.appendStartEventsAndTask(c, shard, r, runId, now);
            c.commit();
            return new StartResult(runId, true, java.util.List.of());
        }
    }
}
