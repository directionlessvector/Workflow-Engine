package dev.dwe.sim;

import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.server.history.AppendRequest;
import dev.dwe.server.history.AppendResult;
import dev.dwe.server.history.ChangeResult;
import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.history.StartResult;
import dev.dwe.server.history.StateChange;
import dev.dwe.server.shard.ShardContext;
import dev.dwe.sim.check.WriteLog;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;

/**
 * The real store, announcing each write (shard, the range id its caller holds, run, event ids) to the {@link WriteLog}
 * before it runs. It adds nothing to the write; the log keeps the announcement only if the commit then succeeds
 * ({@link SimDataSource}), so a rolled-back write never appears and a write that committed but threw still does.
 */
public class RecordingHistoryStore extends HistoryStore {

    private final WriteLog log;

    public RecordingHistoryStore(DataSource dataSource, WriteLog log) {
        super(dataSource);
        this.log = log;
    }

    @Override
    public StartResult start(ShardContext shard, StartWorkflowRequest request, UUID runId, Instant now) {
        log.begin("start", shard.shardId(), shard.rangeId(), request.workflowId(), runId, 1, 2);
        try {
            return super.start(shard, request, runId, now);
        } finally {
            log.end();
        }
    }

    @Override
    public AppendResult append(ShardContext shard, AppendRequest request) {
        log.begin("append", shard.shardId(), shard.rangeId(), request.workflowId(), request.runId(),
                request.expectedNextEventId(), request.expectedNextEventId() + request.events().size() - 1);
        try {
            return super.append(shard, request);
        } finally {
            log.end();
        }
    }

    @Override
    public ChangeResult change(ShardContext shard, StateChange change) {
        log.begin("change", shard.shardId(), shard.rangeId(), change.workflowId(), change.runId(), -1, -1);
        change.extras().transitions().stream()
                .filter(t -> t.toState() == dev.dwe.server.history.ActivityRow.STARTED && t.fromState() != dev.dwe.server.history.ActivityRow.STARTED)
                .forEach(t -> log.noteActivityStart(t.scheduledEventId(), t.toAttempt()));
        try {
            return super.change(shard, change);
        } finally {
            log.end();
        }
    }
}
