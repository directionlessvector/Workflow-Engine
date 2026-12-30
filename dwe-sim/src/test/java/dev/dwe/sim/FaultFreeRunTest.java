package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.command.Command;
import dev.dwe.server.history.RequestIdConflictException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/** S1: the driver over the real engine with no faults. Every checker and the outcome check must stay silent. */
class FaultFreeRunTest {

    /** Seeds pick the cluster shape too, so routing, fair share and reload vary with the seed. */
    static SimCluster clusterFor(long seed) {
        return switch ((int) (seed % 3)) {
            case 0 -> Clusters.get(1, 1);
            case 1 -> Clusters.get(2, 3);
            default -> Clusters.get(3, 4);
        };
    }

    static Driver.Verdict run(long seed, int workflows) {
        return Driver.run(clusterFor(seed), new Driver.Options(seed, workflows).withTrace());
    }

    @Test
    void aFaultFreeRunOf100WorkflowsEndsWithNoViolations() {
        for (long seed = 1; seed <= 6; seed++) {
            var v = run(seed, 100);

            assertThat(v.violations()).as("seed %d", seed).isEmpty();
            assertThat(v.quiescent()).as("seed %d reached quiescence", seed).isTrue();
            assertThat(v.completed() + v.failed()).as("seed %d terminal runs", seed).isEqualTo(v.runs());
            assertThat(v.runs()).as("a run per workflow, plus legal restarts of closed ids").isGreaterThanOrEqualTo(100);
        }
    }

    @Test
    void anExhaustedActivityIsATerminalFailureNotAViolation() {
        var v = run(4, 100);

        assertThat(v.failed()).as("some plans exhaust their retries").isGreaterThan(0);
        assertThat(v.completed()).as("others complete").isGreaterThan(0);
        assertThat(v.violations()).isEmpty();
    }

    @Test
    void tasksStayInFlightWhileOtherStepsRun() {
        var trace = run(2, 100).trace();

        // a workflow task is polled, then at least 3 other steps (including a clock or timer step) run, then it is answered
        boolean found = false;
        for (int i = 0; i < trace.size() && !found; i++) {
            String line = trace.get(i);
            if (!line.contains("POLL_WT") || !line.contains(" -> ")) {
                continue;
            }
            String task = line.substring(line.indexOf(" -> ") + 4).split(" ")[0];
            for (int j = i + 1; j < trace.size(); j++) {
                if (trace.get(j).contains("ANSWER_WT") && trace.get(j).contains(task)) {
                    List<String> between = trace.subList(i + 1, j);
                    found = between.size() >= 3 && between.stream().anyMatch(l -> l.contains("ADVANCE") || l.contains("FIRE"));
                    break;
                }
            }
        }
        assertThat(found).isTrue();
    }

    @Test
    void emptyPollsAndLateAnswersAreStepsOfTheirOwn() {
        var ops = run(1, 100).ops();

        assertThat(ops).containsKeys("POLL_WT", "ANSWER_WT", "POLL_ACT", "ANSWER_ACT", "ADVANCE", "FIRE", "SCAN", "START");
    }

    @Test
    void restartingACompletedIdIsLegalAndAReusedRequestIdIsRefused() throws Exception {
        SimCluster c = Clusters.get(1, 1);
        c.reset(1);
        var wf = c.server(0).workflows();
        var poll = new PollTaskRequest(SimWorkflow.TASK_QUEUE, "w");
        var first = wf.start(new StartWorkflowRequest("same", SimWorkflow.TYPE, SimWorkflow.TASK_QUEUE, TextNode.valueOf("x"), "req-1", null));
        var task = wf.pollWorkflowTask(poll).orElseThrow();
        wf.completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(task.taskToken(),
                List.of(new Command.CompleteWorkflowExecution(TextNode.valueOf("done")))));

        var second = wf.start(new StartWorkflowRequest("same", SimWorkflow.TYPE, SimWorkflow.TASK_QUEUE, TextNode.valueOf("x"), null, null));
        assertThat(second.runId()).isNotEqualTo(first.runId());

        org.junit.jupiter.api.Assertions.assertThrows(RequestIdConflictException.class, () -> wf.start(
                new StartWorkflowRequest("another", SimWorkflow.TYPE, SimWorkflow.TASK_QUEUE, TextNode.valueOf("x"), "req-1", null)));
    }

    @Test
    void twoTimersDueAtTheSameInstantBothFireAndNeitherFiresEarly() throws Exception {
        SimCluster c = Clusters.get(1, 1);
        c.reset(1);
        var s = c.server(0);
        var poll = new PollTaskRequest(SimWorkflow.TASK_QUEUE, "w");
        for (String id : List.of("t-a", "t-b")) {
            s.workflows().start(new StartWorkflowRequest(id, SimWorkflow.TYPE, SimWorkflow.TASK_QUEUE, TextNode.valueOf("x"), null, null));
            var task = s.workflows().pollWorkflowTask(poll).orElseThrow();
            s.workflows().completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(task.taskToken(),
                    List.of(new Command.StartTimer("t-1", Duration.ofSeconds(3)))));
        }
        c.advanceAll(Duration.ofSeconds(2));
        s.timers().runDue();
        assertThat(s.workflows().pollWorkflowTask(poll)).as("nothing fires at 2 s").isEmpty();

        c.advanceAll(Duration.ofSeconds(1));
        s.timers().runDue();
        assertThat(s.workflows().pollWorkflowTask(poll)).isPresent();
        assertThat(s.workflows().pollWorkflowTask(poll)).isPresent();
    }
}
