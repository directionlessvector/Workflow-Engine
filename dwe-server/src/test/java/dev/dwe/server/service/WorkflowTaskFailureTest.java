package dev.dwe.server.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.common.Failure;
import dev.dwe.common.api.RespondWorkflowTaskFailedRequest;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.server.history.ExecutionState;
import dev.dwe.server.history.InvalidCommandException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Invariant 6: a workflow task that fails is retried forever with backoff and never fails the run,
 * and a failing run's history stops growing (only the first consecutive failure is recorded).
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class WorkflowTaskFailureTest extends ServiceTest {

    private static final Failure BOOM = new Failure("IllegalStateException", "workflow bug", "");

    private void fail(dev.dwe.common.api.PollWorkflowTaskResponse task) {
        service.failWorkflowTask(new RespondWorkflowTaskFailedRequest(task.taskToken(), BOOM));
    }

    private int wtFailures() {
        return count("SELECT wt_failures FROM workflow_executions");
    }

    private long retryDelaySeconds() {
        Instant fireAt = jdbc.queryForObject("SELECT fire_at FROM timer_tasks WHERE kind = 7", java.sql.Timestamp.class).toInstant();
        return Duration.between(clock.instant(), fireAt).toSeconds();
    }

    @Test
    void aFailingTaskIsRetriedWithGrowingDelaysTheRunStaysRunningAndHistoryStopsGrowing() throws Exception {
        var task = pollWorkflow();
        List<Long> delays = new ArrayList<>();
        int eventsAfterFirstFailure = -1;

        for (int i = 1; i <= 5; i++) {
            fail(task);
            assertEquals(ExecutionState.RUNNING, count("SELECT state FROM workflow_executions"), "the run never fails because a task did");
            assertEquals(i, wtFailures());
            if (i == 1) {
                eventsAfterFirstFailure = history().size();
            }
            long delay = retryDelaySeconds();
            delays.add(delay);
            advance(Duration.ofSeconds(delay - 1));
            assertTrue(service.pollWorkflowTask(POLL).isEmpty(), "the retry must not come before its delay");
            advance(Duration.ofSeconds(1));
            task = pollWorkflow();
            assertEquals(2, task.taskToken().scheduledEventId(), "it is the same task, retried");
        }

        assertEquals(List.of(1L, 2L, 4L, 8L, 16L), delays, "retry delays grow");
        assertEquals(1, events(Event.WorkflowTaskFailed.class).size(), "only the first consecutive failure is recorded");
        assertEquals(eventsAfterFirstFailure, history().size(), "the history stopped growing after the first failure");
    }

    @Test
    void whenTheWorkflowIsFixedTheSameTaskCompletesAndTheRunFinishesFromItsHistory() throws Exception {
        var task = pollWorkflow();
        fail(task);
        advance(Duration.ofSeconds(1));
        fail(pollWorkflow());
        advance(Duration.ofSeconds(2));
        var fixed = pollWorkflow();

        completeWorkflow(fixed, new Command.CompleteWorkflowExecution(null));

        assertEquals(ExecutionState.COMPLETED, count("SELECT state FROM workflow_executions"));
        assertEquals(0, wtFailures(), "the failure count is reset by the success");
        var types = history().stream().map(e -> e.getClass().getSimpleName()).toList();
        assertEquals(List.of("WorkflowExecutionStarted", "WorkflowTaskScheduled", "WorkflowTaskStarted",
                "WorkflowTaskFailed", "WorkflowTaskCompleted", "WorkflowExecutionCompleted"), types);
    }

    @Test
    void anInvalidCommandBatchFailsTheTaskAndAppendsNoneOfItsCommands() throws Exception {
        var task = pollWorkflow();

        assertThrows(InvalidCommandException.class, () -> completeWorkflow(task,
                schedule("charge", retry(3), timeouts()), new Command.StartTimer(" ", Duration.ofSeconds(1))));

        assertEquals(0, events(Event.ActivityTaskScheduled.class).size(), "invariant 5: nothing from a bad batch is appended");
        assertEquals(1, events(Event.WorkflowTaskFailed.class).size());
        assertEquals(1, wtFailures());
        assertEquals(1, count("SELECT count(*) FROM timer_tasks WHERE kind = 7"), "and the task will be retried");
    }

    @Test
    void aWorkerThatDiesHoldingTheTaskIsRecoveredByTheWorkflowTaskTimeout() throws Exception {
        pollWorkflow(); // the worker takes the task and is never heard from again

        advance(Duration.ofSeconds(10)); // the workflow task timeout
        assertEquals(1, events(Event.WorkflowTaskTimedOut.class).size());
        assertEquals(1, wtFailures());
        advance(Duration.ofSeconds(1)); // the retry delay
        var again = pollWorkflow();

        completeWorkflow(again, new Command.CompleteWorkflowExecution(null));
        assertEquals(ExecutionState.COMPLETED, count("SELECT state FROM workflow_executions"));
    }

    @Test
    void aCompletionBeforeTheTimeoutMeansTheTimeoutDoesNothing() throws Exception {
        var task = pollWorkflow();
        completeWorkflow(task, new Command.CompleteWorkflowExecution(null));
        int events = history().size();

        advance(Duration.ofMinutes(1));

        assertEquals(events, history().size());
        assertEquals(0, count("SELECT count(*) FROM timer_tasks"));
    }

    @Test
    void aFailureReportForATaskThatIsNotInFlightIsRefused() throws Exception {
        var task = pollWorkflow();
        completeWorkflow(task, new Command.CompleteWorkflowExecution(null));

        assertThrows(StaleTaskException.class, () -> fail(task));
    }

    // ---------------------------------------------------- attempt numbers on workflow tasks

    @Test
    void everyDeliveryOfAWorkflowTaskCarriesItsAttemptNumber() throws Exception {
        var first = pollWorkflow();
        fail(first);
        advance(Duration.ofSeconds(1));
        var second = pollWorkflow();

        assertEquals(1, first.taskToken().attempt());
        assertEquals(2, second.taskToken().attempt());
        assertEquals(first.taskToken().scheduledEventId(), second.taskToken().scheduledEventId(), "same task, new delivery");
    }

    @Test
    void theWorkerThatTimedOutCannotCompleteOrFailTheTaskAfterItWasRedelivered() throws Exception {
        var slow = pollWorkflow();
        advance(Duration.ofSeconds(10)); // the task timeout: the first delivery is given up on
        advance(Duration.ofSeconds(1));
        var retry = pollWorkflow();

        assertThrows(StaleTaskException.class, () -> completeWorkflow(slow, new Command.CompleteWorkflowExecution(null)));
        assertThrows(StaleTaskException.class, () -> fail(slow));
        assertEquals(ExecutionState.RUNNING, count("SELECT state FROM workflow_executions"), "the old worker changed nothing");
        completeWorkflow(retry, new Command.CompleteWorkflowExecution(null));
        assertEquals(ExecutionState.COMPLETED, count("SELECT state FROM workflow_executions"));
    }

    @Test
    void noAnswerIsAcceptedWhileTheTaskIsInBackoff() throws Exception {
        var task = pollWorkflow();
        fail(task); // now waiting for the retry timer

        assertThrows(StaleTaskException.class, () -> completeWorkflow(task, new Command.CompleteWorkflowExecution(null)));
        assertThrows(StaleTaskException.class, () -> fail(task));

        assertEquals(1, wtFailures(), "a refused answer must not move the failure count");
        assertEquals(1, count("SELECT count(*) FROM timer_tasks WHERE kind = 7"), "or disturb the retry timer");
    }

    @Test
    void aLeftoverTimeoutTimerOfAnEarlierDeliveryIsIgnored() throws Exception {
        var first = pollWorkflow(); // delivery 1, timeout timer T1 (attempt 1) armed
        var leftover = jdbc.queryForMap("SELECT * FROM timer_tasks WHERE kind = 4");
        service.failWorkflowTask(new dev.dwe.common.api.RespondWorkflowTaskFailedRequest(
                first.taskToken(), new dev.dwe.common.Failure("E", "boom", "")));
        advance(Duration.ofSeconds(1));
        var second = pollWorkflow(); // delivery 2, its own timeout timer, wt_failures = 1
        // A copy of T1 survives somewhere (a cancel that missed it): it must not time out delivery 2.
        jdbc.update("INSERT INTO timer_tasks (shard_id, task_id, fire_at, workflow_id, run_id, kind, started_event_id, attempt)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)", leftover.get("shard_id"), leftover.get("task_id"), leftover.get("fire_at"),
                leftover.get("workflow_id"), leftover.get("run_id"), leftover.get("kind"), leftover.get("started_event_id"),
                leftover.get("attempt"));

        advance(Duration.ofSeconds(9)); // T1 is due now; delivery 2's own timer is not

        assertEquals(1, count("SELECT wt_failures FROM workflow_executions"), "the stale timer must not count as a failure");
        assertEquals(1, count("SELECT count(*) FROM timer_tasks WHERE kind = 4"), "only delivery 2's own timer is left");
        completeWorkflow(second); // delivery 2 is still the one in flight
    }
}
