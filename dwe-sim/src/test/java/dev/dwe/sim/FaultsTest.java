package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class FaultsTest {

    @Test
    void aCommitExceptionRemembersTheWorkflowItHit() throws Exception {
        Faults f = new Faults();
        f.armCommitException(1);
        f.afterStoreCommit("append wf-1", "wf-1"); // skipped
        assertThat(f.hitWorkflows()).isEmpty();
        assertThatThrownBy(() -> f.afterStoreCommit("append wf-2", "wf-2")).isInstanceOf(InjectedFault.class);
        f.afterStoreCommit("append wf-3", "wf-3"); // disarmed after one
        assertThat(f.hitWorkflows()).containsExactly("wf-2");
    }

    @Test
    void clearForgetsWhatWasHit() {
        Faults f = new Faults();
        f.armCommitException();
        assertThatThrownBy(() -> f.afterStoreCommit("start wf-9", "wf-9")).isInstanceOf(InjectedFault.class);
        f.clear();
        assertThat(f.hitWorkflows()).isEmpty();
    }
}
