package dev.dwe.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.examples.order.Order;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Phase 1, exit criterion 2: kill the worker between charge and reserve, start another, and the
 * workflow completes with charge executed exactly once. "Executed" is counted by the downstream
 * in this process, so the count survives the kill.
 *
 * <p>There are no timeouts yet (Phase 2), so the kill must land when nothing is in flight:
 * worker A is started with {@code --max-workflow-tasks=1}, so after its one workflow task its
 * workflow poller stops, and after charge completes it has nothing to hold. The server's poll
 * timeout is short and the test waits it out, so A's abandoned long poll cannot be handed
 * reserve once it is scheduled.
 */
class WorkerKillTest {

    private static final Duration SERVER_POLL_TIMEOUT = Duration.ofSeconds(2);

    private E2eHarness harness;

    @BeforeEach
    void startDeployment() throws Exception {
        harness = new E2eHarness(SERVER_POLL_TIMEOUT);
    }

    @AfterEach
    void stopDeployment() throws Exception {
        harness.close();
    }

    @Test
    @Timeout(240)
    void killingTheWorkerBetweenChargeAndReserveStillCompletesWithChargeRunOnce() throws Exception {
        Process workerA = harness.startWorker("A", 1);
        UUID run = harness.startOrder("order-1", new Order("order-1", 4999));

        // charge has run and been recorded, the next workflow task is scheduled, nobody takes it.
        E2eHarness.await(() -> harness.nextEventId("order-1") == 9 && harness.downstream().count("/charge") == 1,
                Duration.ofSeconds(60), "charge to complete and the second workflow task to be scheduled");

        workerA.destroyForcibly(); // SIGKILL: no shutdown hooks, no goodbye
        workerA.waitFor();
        assertNotEquals(0, workerA.exitValue());

        // Let A's abandoned long poll expire on the server before anyone else could be matched to it.
        Thread.sleep(SERVER_POLL_TIMEOUT.toMillis() + 1500);
        assertEquals(9, harness.nextEventId("order-1"), "with A dead, the run must be exactly where it was");
        assertEquals(0, harness.state("order-1"), "RUNNING");
        assertEquals(0, harness.downstream().count("/reserve"));

        harness.startWorker("B", 0);
        E2eHarness.await(() -> harness.state("order-1") == 1, Duration.ofSeconds(90), "order-1 to complete on worker B");

        assertEquals(PlaceOrderEndToEndTest.EXPECTED_HISTORY, PlaceOrderEndToEndTest.describe(harness.history("order-1", run)));
        assertEquals(1, harness.downstream().count("/charge"), "charge ran exactly once across the kill");
        assertEquals(1, harness.downstream().count("/reserve"));
        assertTrue(harness.downstream().calls().get(0).startsWith("/charge"), "charge happened first");
    }
}
