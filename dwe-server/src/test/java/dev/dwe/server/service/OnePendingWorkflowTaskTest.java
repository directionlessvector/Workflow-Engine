package dev.dwe.server.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.Failure;
import dev.dwe.common.api.PollActivityTaskResponse;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondWorkflowTaskFailedRequest;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.server.history.ExecutionState;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * A run has at most one pending workflow task (ADR-021). An event that arrives while one is pending is
 * appended and schedules nothing; when the task completes, a new one is scheduled in the same transaction
 * if events arrived after its Started event. Everything goes through the service API; the database decides.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class OnePendingWorkflowTaskTest extends ServiceTest {

    private PollActivityTaskResponse first;
    private PollActivityTaskResponse second;

    /** Task 1 schedules two activities in one batch; both are started by a worker. */
    private void twoActivitiesInFlight() throws InterruptedException {
        completeWorkflow(pollWorkflow(),
                schedule("charge", retry(1), timeouts()),
                schedule("reserve", retry(1), timeouts()));
        first = pollActivity();
        second = pollActivity();
    }

    private void completeActivity(PollActivityTaskResponse a) {
        service.completeActivityTask(new RespondActivityTaskCompletedRequest(a.taskToken(), TextNode.valueOf("ok")));
    }

    private void assertSecondCompletionIsSeenAndRunFinishes(PollWorkflowTaskResponse last) {
        long completions = last.history().stream().filter(e -> e instanceof Event.ActivityTaskCompleted).count();
        assertEquals(2, completions, "the workflow must see both activity results");
        completeWorkflow(last, new Command.CompleteWorkflowExecution(TextNode.valueOf("done")));
        assertEquals(1, events(Event.WorkflowExecutionCompleted.class).size(), "the run finishes");
        assertEquals(ExecutionState.COMPLETED,
                count("SELECT state FROM workflow_executions"), "and is closed");
    }

    @Test
    void anEventThatArrivesWhileTheTaskIsInBackoffSchedulesNoSecondTaskAndIsSeenByTheNextOne() throws Exception {
        twoActivitiesInFlight();
        completeActivity(first); // schedules task 2
        var task2 = pollWorkflow();
        service.failWorkflowTask(new RespondWorkflowTaskFailedRequest(task2.taskToken(), new Failure("E", "boom", "")));

        completeActivity(second); // arrives during backoff

        assertEquals(2, events(Event.WorkflowTaskScheduled.class).size(), "only the first two tasks exist: nothing was scheduled for the late event");
        advance(Duration.ofSeconds(1));
        var redelivered = pollWorkflow();
        assertEquals(2, redelivered.taskToken().attempt());
        completeWorkflow(redelivered); // answers with no commands: it has not seen the late event

        assertEquals(3, events(Event.WorkflowTaskScheduled.class).size(), "completion scheduled the task that sees it");
        assertSecondCompletionIsSeenAndRunFinishes(pollWorkflow());
    }

    @Test
    void anEventThatArrivesWhileTheTaskIsInFlightSchedulesNoSecondTaskAndIsSeenByTheNextOne() throws Exception {
        twoActivitiesInFlight();
        completeActivity(first);
        var task2 = pollWorkflow();

        completeActivity(second); // arrives while task 2 is in flight

        assertEquals(2, events(Event.WorkflowTaskScheduled.class).size(), "nothing was scheduled for the event");
        completeWorkflow(task2); // the worker answers from what it saw

        assertEquals(3, events(Event.WorkflowTaskScheduled.class).size());
        assertSecondCompletionIsSeenAndRunFinishes(pollWorkflow());
    }

    @Test
    void aTaskThatSawEverythingSchedulesNothingAfterItself() throws Exception {
        twoActivitiesInFlight();
        completeActivity(first);
        completeActivity(second); // both before task 2 starts: task 2 sees both
        var task2 = pollWorkflow();
        assertEquals(2, events(Event.WorkflowTaskScheduled.class).size());

        completeWorkflow(task2);

        assertEquals(2, events(Event.WorkflowTaskScheduled.class).size(), "no event arrived after its Started event");
        assertEquals(0, count("SELECT count(*) FROM transfer_tasks WHERE kind = 0"), "and no task is waiting");
    }

    @Test
    void aTaskThatFailedOnceAndSawEverythingStillSchedulesNothingAfterItself() throws Exception {
        completeWorkflow(pollWorkflow(), schedule("charge", retry(1), timeouts()));
        var started = pollActivity();
        completeActivity(started);
        var task2 = pollWorkflow();
        service.failWorkflowTask(new RespondWorkflowTaskFailedRequest(task2.taskToken(), new Failure("E", "boom", "")));
        advance(Duration.ofSeconds(1));
        var redelivered = pollWorkflow(); // its own WorkflowTaskFailed record is after its Started event: not an arrival

        completeWorkflow(redelivered);

        assertEquals(2, events(Event.WorkflowTaskScheduled.class).size(), "nothing arrived but the failure record itself");
        assertEquals(0, count("SELECT count(*) FROM transfer_tasks WHERE kind = 0"));
    }

    @Test
    void aTaskThatClosesTheRunSchedulesNoSuccessorEvenIfEventsArrived() throws Exception {
        twoActivitiesInFlight();
        completeActivity(first);
        var task2 = pollWorkflow();
        completeActivity(second); // arrives while task 2 is in flight

        completeWorkflow(task2, new Command.CompleteWorkflowExecution(TextNode.valueOf("done")));

        assertEquals(2, events(Event.WorkflowTaskScheduled.class).size(), "a closed run needs no further task");
        assertEquals(0, count("SELECT count(*) FROM transfer_tasks WHERE kind = 0"));
        assertEquals(ExecutionState.COMPLETED, count("SELECT state FROM workflow_executions"));
    }
}
