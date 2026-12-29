package dev.dwe.server.matching;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.server.history.TransferTask;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class MatchingServiceTest {

    private final MatchingService matching = new MatchingService();
    private final ExecutorService threads = Executors.newCachedThreadPool();

    @AfterEach
    void stop() {
        threads.shutdownNow();
    }

    private static TransferTask task(long id, int kind, String queue) {
        return new TransferTask(0, id, kind, "wf-" + id, UUID.randomUUID(), 2, queue);
    }

    private CompletableFuture<Optional<TransferTask>> pollAsync(int kind, String queue, Duration timeout) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return matching.poll(kind, queue, timeout);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }, threads);
    }

    @Test
    void aWaitingPollerReceivesATaskPushedAfterItStartedWaiting() throws Exception {
        var poller = pollAsync(TransferTask.WORKFLOW, "orders", Duration.ofSeconds(10));
        while (matching.waiting(TransferTask.WORKFLOW, "orders") == 0) {
            Thread.sleep(5);
        }
        var task = task(1, TransferTask.WORKFLOW, "orders");

        matching.push(task);

        assertEquals(Optional.of(task), poller.get(5, TimeUnit.SECONDS));
    }

    @Test
    void tasksAreHandedOutInTheOrderTheyWerePushed() throws Exception {
        matching.push(task(1, TransferTask.WORKFLOW, "orders"));
        matching.push(task(2, TransferTask.WORKFLOW, "orders"));
        matching.push(task(3, TransferTask.WORKFLOW, "orders"));

        assertEquals(1, matching.poll(TransferTask.WORKFLOW, "orders", Duration.ZERO).orElseThrow().taskId());
        assertEquals(2, matching.poll(TransferTask.WORKFLOW, "orders", Duration.ZERO).orElseThrow().taskId());
        assertEquals(3, matching.poll(TransferTask.WORKFLOW, "orders", Duration.ZERO).orElseThrow().taskId());
    }

    @Test
    void queuesAreSeparatedByKindAndByTaskQueue() throws Exception {
        matching.push(task(1, TransferTask.ACTIVITY, "orders"));
        matching.push(task(2, TransferTask.WORKFLOW, "payments"));

        assertEquals(Optional.empty(), matching.poll(TransferTask.WORKFLOW, "orders", Duration.ofMillis(50)));
        assertEquals(1, matching.poll(TransferTask.ACTIVITY, "orders", Duration.ZERO).orElseThrow().taskId());
        assertEquals(2, matching.poll(TransferTask.WORKFLOW, "payments", Duration.ZERO).orElseThrow().taskId());
    }

    @Test
    void aPollWithNothingToDoReturnsEmptyAfterItsTimeout() throws Exception {
        long start = System.nanoTime();

        var result = matching.poll(TransferTask.WORKFLOW, "orders", Duration.ofMillis(200));

        assertEquals(Optional.empty(), result);
        assertTrue((System.nanoTime() - start) / 1_000_000 >= 180);
    }

    @Test
    void oneTaskGoesToExactlyOneOfTwoWaitingPollers() throws Exception {
        var p1 = pollAsync(TransferTask.WORKFLOW, "orders", Duration.ofMillis(600));
        var p2 = pollAsync(TransferTask.WORKFLOW, "orders", Duration.ofMillis(600));
        while (matching.waiting(TransferTask.WORKFLOW, "orders") < 2) {
            Thread.sleep(5);
        }

        matching.push(task(1, TransferTask.WORKFLOW, "orders"));

        long winners = List.of(p1.get(5, TimeUnit.SECONDS), p2.get(5, TimeUnit.SECONDS)).stream()
                .filter(Optional::isPresent).count();
        assertEquals(1, winners);
    }

    /** A killed worker's long poll can outlive it; once its timeout passes it must be gone. */
    @Test
    void aPollerWhoseTimeoutHasExpiredNeverReceivesATaskPushedLater() throws Exception {
        var expired = pollAsync(TransferTask.ACTIVITY, "payments", Duration.ofMillis(100));
        assertEquals(Optional.empty(), expired.get(5, TimeUnit.SECONDS));
        assertEquals(0, matching.waiting(TransferTask.ACTIVITY, "payments"));

        matching.push(task(1, TransferTask.ACTIVITY, "payments"));

        assertEquals(1, matching.pending(TransferTask.ACTIVITY, "payments"), "the task waits for a live poller");
        assertFalse(expired.get().isPresent());
        assertEquals(1, matching.poll(TransferTask.ACTIVITY, "payments", Duration.ZERO).orElseThrow().taskId());
    }

    @Test
    void resetReplacesEverythingInMemoryWithTheGivenTasksInTaskIdOrder() throws Exception {
        matching.push(task(99, TransferTask.WORKFLOW, "orders"));

        matching.reset(List.of(task(7, TransferTask.WORKFLOW, "orders"), task(5, TransferTask.WORKFLOW, "orders")));

        assertEquals(5, matching.poll(TransferTask.WORKFLOW, "orders", Duration.ZERO).orElseThrow().taskId());
        assertEquals(7, matching.poll(TransferTask.WORKFLOW, "orders", Duration.ZERO).orElseThrow().taskId());
        assertEquals(Optional.empty(), matching.poll(TransferTask.WORKFLOW, "orders", Duration.ZERO));
    }
}
