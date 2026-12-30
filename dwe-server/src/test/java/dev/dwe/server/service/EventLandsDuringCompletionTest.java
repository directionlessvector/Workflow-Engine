package dev.dwe.server.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.server.history.HistoryStore;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * CHARACTERISATION, not a statement of intent: what happens today when an event lands between
 * {@code completeWorkflowTask}'s in-flight check and its append. The append's next_event_id condition
 * fails, the worker's answer is dropped (409 STALE_TASK), the worker only logs it, and the task stays
 * in flight until its 10 s timeout fires. Nothing is lost or corrupted; the cost is latency and a
 * WorkflowTaskTimedOut event. Reported to the user in checkpoint C; deliberately not fixed yet.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class EventLandsDuringCompletionTest extends ServiceTest {

    @MockitoSpyBean
    HistoryStore store;

    @Test
    void anEventLandingBeforeTheAppendDropsTheAnswerAndTheRunWaitsForTheTaskTimeout() throws Exception {
        completeWorkflow(pollWorkflow(), schedule("charge", retry(1), timeouts()), schedule("reserve", retry(1), timeouts()));
        var first = pollActivity();
        var second = pollActivity();
        service.completeActivityTask(new RespondActivityTaskCompletedRequest(first.taskToken(), TextNode.valueOf("ok")));
        var task = pollWorkflow(); // task 2 has seen the first result only

        // The second result is appended after the in-flight check passed and before the answer's append.
        doAnswer(call -> {
            service.completeActivityTask(new RespondActivityTaskCompletedRequest(second.taskToken(), TextNode.valueOf("ok")));
            return call.callRealMethod();
        }).doCallRealMethod().when(store).append(any(), any());

        assertThrows(StaleTaskException.class, () -> completeWorkflow(task), "the answer is dropped");

        assertEquals(0, events(Event.WorkflowTaskCompleted.class).stream().filter(e -> e.scheduledEventId() == task.taskToken().scheduledEventId()).count(),
                "nothing of the answer was appended");
        assertEquals(0, count("SELECT count(*) FROM transfer_tasks WHERE kind = 0"), "and no task is waiting to pick the event up");
        advance(Duration.ofSeconds(9));
        assertEquals(0, events(Event.WorkflowTaskTimedOut.class).size(), "nothing happens for the whole timeout");
        advance(Duration.ofSeconds(1)); // the task timeout fires
        assertEquals(1, events(Event.WorkflowTaskTimedOut.class).size());

        advance(Duration.ofSeconds(1)); // backoff over: the same task is re-delivered
        var redelivered = pollWorkflow();
        assertEquals(2, redelivered.taskToken().attempt());
        completeWorkflow(redelivered); // it has not seen the late result either (it follows its Started event)
        var successor = pollWorkflow(); // the one-pending-task rule schedules the task that does
        completeWorkflow(successor, new Command.CompleteWorkflowExecution(TextNode.valueOf("done")));
        assertEquals(1, events(Event.WorkflowExecutionCompleted.class).size(), "the run still finishes, correctly, after the delay");
    }
}
