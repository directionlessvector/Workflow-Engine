package dev.dwe.server.history;

import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.server.shard.ShardContext;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;

/** A way of performing the start write, so the fencing test can run against wrong ones too. */
interface StartPath {

    StartResult start(DataSource dataSource, ShardContext shard, StartWorkflowRequest request, UUID runId, Instant now)
            throws Exception;
}
