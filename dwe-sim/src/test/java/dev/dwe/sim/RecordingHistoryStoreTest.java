package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.event.Event;
import dev.dwe.server.history.AppendRequest;
import dev.dwe.server.history.HistoryConflictException;
import dev.dwe.server.history.StateExtras;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The write log holds writes that committed, and only those. */
class RecordingHistoryStoreTest {

    private static StartWorkflowRequest request(String id) {
        return new StartWorkflowRequest(id, SimWorkflow.TYPE, SimWorkflow.TASK_QUEUE, null, null, null);
    }

    @Test
    void aCommittedStartIsLoggedWithItsRangeIdAndEventIds() {
        SimCluster c = Clusters.get(1, 1);
        c.reset(1);
        var run = c.server(0).workflows().start(request("logged"));
        var writes = c.writeLog().writes();
        assertThat(writes).hasSize(1);
        var w = writes.get(0);
        assertThat(w.kind()).isEqualTo("start");
        assertThat(w.runId()).isEqualTo(run.runId());
        assertThat(w.rangeId()).isEqualTo(c.server(0).shards().shardFor("logged").rangeId());
        assertThat(w.firstEventId()).isEqualTo(1);
        assertThat(w.lastEventId()).isEqualTo(2);
    }

    @Test
    void aWriteThatRolledBackNeverAppears() {
        SimCluster c = Clusters.get(1, 1);
        c.reset(1);
        var run = c.server(0).workflows().start(request("rolled-back"));
        int before = c.writeLog().writes().size();
        var shard = c.server(0).shards().shardFor("rolled-back");
        // expected next_event_id is wrong: the conditional update matches no row and the transaction rolls back
        var events = List.<Event>of(new Event.WorkflowTaskScheduled(99, java.time.Instant.EPOCH, SimWorkflow.TASK_QUEUE));
        assertThatThrownBy(() -> c.server(0).history().append(shard,
                new AppendRequest("rolled-back", run.runId(), 99, events, List.of(), List.of(), null, StateExtras.none())))
                .isInstanceOf(HistoryConflictException.class);
        assertThat(c.writeLog().writes()).hasSize(before);
    }

    @Test
    void theStoreInUseIsTheRecordingOne() {
        SimCluster c = Clusters.get(1, 1);
        assertThat(c.server(0).history()).isInstanceOf(RecordingHistoryStore.class);
    }
}
