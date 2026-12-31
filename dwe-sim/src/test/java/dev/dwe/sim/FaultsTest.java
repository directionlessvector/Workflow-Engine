package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.dwe.sim.check.WriteLog;
import org.junit.jupiter.api.Test;

class FaultsTest {

    private static final java.util.UUID RUN_A = new java.util.UUID(0, 1);
    private static final java.util.UUID RUN_B = new java.util.UUID(0, 2);

    @Test
    void aCommitExceptionOnTheCommitThatStartsAnActivityLosesThatAttempt() throws Exception {
        Faults f = new Faults();
        f.armCommitException();
        assertThatThrownBy(() -> f.afterStoreCommit("change wf-2", RUN_A, new WriteLog.ActivityStart(7, 2), 0)).isInstanceOf(InjectedFault.class);
        assertThat(f.lostAttempts().of(RUN_A)).containsEntry(7L, java.util.Set.of(2));
    }

    @Test
    void aCommitExceptionOnAnyOtherWriteLosesNoAttempt() throws Exception {
        Faults f = new Faults();
        f.armCommitException();
        assertThatThrownBy(() -> f.afterStoreCommit("append wf-3", RUN_A, null, 0)).isInstanceOf(InjectedFault.class);
        assertThat(f.lostAttempts().isEmpty()).isTrue();
    }

    @Test
    void aSkippedCommitLosesNothingAndClearForgetsEverything() throws Exception {
        Faults f = new Faults();
        f.armCommitException(1);
        f.afterStoreCommit("change wf-1", RUN_A, new WriteLog.ActivityStart(5, 1), 0); // skipped
        assertThat(f.lostAttempts().isEmpty()).isTrue();
        f.recordLostAttempt(RUN_A, 4, 1);
        f.clear();
        assertThat(f.lostAttempts().isEmpty()).isTrue();
    }

    @Test
    void aWorkerFaultRecordsTheAttemptItCost() {
        Faults f = new Faults();
        f.recordLostAttempt(RUN_A, 6, 1);
        f.recordLostAttempt(RUN_A, 6, 2);
        assertThat(f.lostAttempts().of(RUN_A)).containsEntry(6L, java.util.Set.of(1, 2));
    }

    @Test
    void aLossIsKeyedByRunNotByWorkflowId() {
        // one workflow id, two runs, the same scheduled event id: a loss in run B says nothing about run A
        Faults f = new Faults();
        f.recordLostAttempt(RUN_B, 5, 1);
        assertThat(f.lostAttempts().of(RUN_A)).isEmpty();
        assertThat(f.lostAttempts().of(RUN_B)).containsEntry(5L, java.util.Set.of(1));
    }

    @Test
    void anOwnerDropAfterTheNthCommitKillsThatServerAndSurfacesAFailure() throws Exception {
        Faults f = new Faults();
        var killed = new java.util.ArrayList<Integer>();
        f.setDropper(server -> {
            killed.add(server);
            return java.util.Set.of(1, 2);
        });
        f.armOwnerDropAfterCommit(1);
        f.afterStoreCommit("append wf-1", RUN_A, null, 1); // skipped
        assertThat(killed).isEmpty();
        assertThatThrownBy(() -> f.afterStoreCommit("change wf-2", RUN_A, new WriteLog.ActivityStart(7, 1), 1)).isInstanceOf(InjectedFault.class);
        assertThat(killed).containsExactly(1);
        assertThat(f.takePendingDrops()).containsExactly(new Faults.Dropped(1, java.util.Set.of(1, 2)));
        assertThat(f.lostAttempts().of(RUN_A)).as("it died holding a freshly started attempt").containsEntry(7L, java.util.Set.of(1));
        f.afterStoreCommit("append wf-3", RUN_A, null, 1); // disarmed after one
        assertThat(killed).hasSize(1);
    }
}
