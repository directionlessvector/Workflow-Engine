package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import dev.dwe.common.api.PollTaskRequest;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** The driver polls on purpose when nothing is queued; it must never sit out a long-poll timeout. */
class EmptyPollTest {

    @Test
    void anEmptyPollReturnsAtOnceForWorkflowAndActivityTasks() throws Exception {
        try (SimCluster c = SimCluster.start(SimCluster.Options.of(1))) {
            var wf = c.server(0).workflows();
            var req = new PollTaskRequest("orders", "w");
            long start = System.nanoTime();
            for (int i = 0; i < 20; i++) {
                assertThat(wf.pollWorkflowTask(req)).isEmpty();
                assertThat(wf.pollActivityTask(req)).isEmpty();
            }
            // 40 empty polls; at the old 50 ms timeout this was 2 s
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(300));
        }
    }
}
