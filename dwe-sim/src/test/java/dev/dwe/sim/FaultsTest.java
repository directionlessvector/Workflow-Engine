package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.dwe.sim.check.WriteLog;
import org.junit.jupiter.api.Test;

class FaultsTest {

    @Test
    void aCommitExceptionOnTheCommitThatStartsAnActivityLosesThatAttempt() throws Exception {
        Faults f = new Faults();
        f.armCommitException();
        assertThatThrownBy(() -> f.afterStoreCommit("change wf-2", "wf-2", new WriteLog.ActivityStart(7, 2))).isInstanceOf(InjectedFault.class);
        assertThat(f.lostAttempts().of("wf-2")).containsEntry(7L, java.util.Set.of(2));
    }

    @Test
    void aCommitExceptionOnAnyOtherWriteLosesNoAttempt() throws Exception {
        Faults f = new Faults();
        f.armCommitException();
        assertThatThrownBy(() -> f.afterStoreCommit("append wf-3", "wf-3", null)).isInstanceOf(InjectedFault.class);
        assertThat(f.lostAttempts().isEmpty()).isTrue();
    }

    @Test
    void aSkippedCommitLosesNothingAndClearForgetsEverything() throws Exception {
        Faults f = new Faults();
        f.armCommitException(1);
        f.afterStoreCommit("change wf-1", "wf-1", new WriteLog.ActivityStart(5, 1)); // skipped
        assertThat(f.lostAttempts().isEmpty()).isTrue();
        f.recordLostAttempt("wf-9", 4, 1);
        f.clear();
        assertThat(f.lostAttempts().isEmpty()).isTrue();
    }

    @Test
    void aWorkerFaultRecordsTheAttemptItCost() {
        Faults f = new Faults();
        f.recordLostAttempt("wf-4", 6, 1);
        f.recordLostAttempt("wf-4", 6, 2);
        assertThat(f.lostAttempts().of("wf-4")).containsEntry(6L, java.util.Set.of(1, 2));
    }
}
