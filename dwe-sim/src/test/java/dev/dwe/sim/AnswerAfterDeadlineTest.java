package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.PollActivityTaskResponse;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import dev.dwe.sdk.internal.WorkflowDefinition;
import dev.dwe.sdk.internal.WorkflowReplayer;
import dev.dwe.server.service.StaleTaskException;
import dev.dwe.sim.check.Snapshot;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Characterises, without changing it, what the engine does with an activity answer that arrives after the
 * start-to-close deadline: the deadline itself decides nothing. Only the timer's firing changes the activity row
 * (ActivityService.requireAttempt checks state and attempt, never the clock). So a past-deadline answer is accepted
 * until the timer has fired, and refused after.
 */
class AnswerAfterDeadlineTest {

    private static final PollTaskRequest POLL = new PollTaskRequest(SimWorkflow.TASK_QUEUE, "w");
    private static final WorkflowDefinition DEFINITION = WorkflowDefinition.of(SimWorkflow.class, SimWorkflowImpl::new);

    private record Started(SimCluster cluster, java.util.UUID runId, PollActivityTaskResponse activity) {}

    /** One workflow with one activity (3 attempts, start-to-close 10 s); the first attempt is polled and held. */
    private static Started oneActivityInFlight(String id) throws Exception {
        SimCluster c = Clusters.get(1, 1);
        c.reset(1);
        var wf = c.server(0).workflows();
        Plan plan = new Plan(List.of(new Plan.Step(false, 0, 3, 10, List.of(Plan.Behavior.OK, Plan.Behavior.OK, Plan.Behavior.OK))));
        var run = wf.start(new StartWorkflowRequest(id, SimWorkflow.TYPE, SimWorkflow.TASK_QUEUE,
                DweJson.mapper().valueToTree(plan.input()), null, null));
        var wt = wf.pollWorkflowTask(POLL).orElseThrow();
        wf.completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(wt.taskToken(),
                WorkflowReplayer.replay(DEFINITION, wt.taskToken().runId(), wt.history())));
        return new Started(c, run.runId(), wf.pollActivityTask(POLL).orElseThrow());
    }

    private static List<Event> history(Started s) {
        return Snapshot.load(s.cluster().dataSource()).eventsOf(s.runId());
    }

    @Test
    void anAnswerPastTheDeadlineButBeforeTheTimerFiresIsAccepted() throws Exception {
        Started s = oneActivityInFlight("late-before-timer");
        s.cluster().advanceAll(Duration.ofSeconds(11)); // past the 10 s deadline; no timer has run
        s.cluster().server(0).workflows()
                .completeActivityTask(new RespondActivityTaskCompletedRequest(s.activity().taskToken(), TextNode.valueOf("r0")));
        assertThat(history(s)).anyMatch(e -> e instanceof Event.ActivityTaskCompleted)
                .anyMatch(e -> e instanceof Event.ActivityTaskStarted st && st.attempt() == 1);
        s.cluster().server(0).timers().runDue(); // the timeout timer was cancelled by the completion
        assertThat(history(s)).noneMatch(e -> e instanceof Event.ActivityTaskTimedOut);
    }

    @Test
    void anAnswerAfterTheTimerHasFiredIsRefusedAsStale() throws Exception {
        Started s = oneActivityInFlight("late-after-timer");
        s.cluster().advanceAll(Duration.ofSeconds(11));
        s.cluster().server(0).timers().runDue(); // the attempt times out: BACKOFF, a retry timer
        assertThatThrownBy(() -> s.cluster().server(0).workflows()
                .completeActivityTask(new RespondActivityTaskCompletedRequest(s.activity().taskToken(), TextNode.valueOf("r0"))))
                .isInstanceOf(StaleTaskException.class);
    }

    @Test
    void anAnswerForAnEarlierAttemptIsRefusedOnceTheNextAttemptHasStarted() throws Exception {
        Started s = oneActivityInFlight("late-after-next-attempt");
        var wf = s.cluster().server(0).workflows();
        s.cluster().advanceAll(Duration.ofSeconds(11));
        s.cluster().server(0).timers().runDue(); // attempt 1 timed out; the retry timer is armed
        s.cluster().advanceAll(Duration.ofSeconds(5));
        s.cluster().server(0).timers().runDue(); // backoff over: attempt 2 is handed to matching
        PollActivityTaskResponse second = wf.pollActivityTask(POLL).orElseThrow();
        assertThat(second.attempt()).isEqualTo(2);
        assertThatThrownBy(() -> wf.completeActivityTask(new RespondActivityTaskCompletedRequest(s.activity().taskToken(), TextNode.valueOf("r0"))))
                .isInstanceOf(StaleTaskException.class);
        wf.completeActivityTask(new RespondActivityTaskCompletedRequest(second.taskToken(), TextNode.valueOf("r0"))); // attempt 2 is still good
    }
}
