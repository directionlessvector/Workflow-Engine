package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.Failure;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.RespondActivityTaskFailedRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.RespondWorkflowTaskFailedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.json.DweJson;
import dev.dwe.sdk.internal.WorkflowDefinition;
import dev.dwe.sdk.internal.WorkflowReplayer;
import dev.dwe.server.history.HistoryConflictException;
import dev.dwe.server.history.TimerGoneException;
import dev.dwe.server.history.TimerTask;
import dev.dwe.sim.check.Snapshot;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * ADR-031: the timer rescan makes it possible for a timer to be fired by two deliveries (one from the heap that was
 * never lost, one from a rescan that found the row after the heap had already dropped it, or two servers' heaps during
 * a takeover). That is harmless only if every timer kind's handler is idempotent on its own row. This fires the same
 * due timer twice, in sequence and from two threads at once, for each of the six kinds, and compares what the
 * database holds with what a single firing leaves.
 */
@Isolated
class DoubleFireTest {

    enum Kind { USER, SCHEDULE_TO_START, START_TO_CLOSE, RETRY, WORKFLOW_TASK_TIMEOUT, WORKFLOW_TASK_RETRY }

    private static final PollTaskRequest POLL = new PollTaskRequest(SimWorkflow.TASK_QUEUE, "w");
    private static final WorkflowDefinition DEFINITION = WorkflowDefinition.of(SimWorkflow.class, SimWorkflowImpl::new);

    private record Armed(SimCluster cluster, UUID runId, TimerTask timer) {}

    private static int kindCode(Kind k) {
        return switch (k) {
            case USER -> TimerTask.USER_TIMER;
            case SCHEDULE_TO_START -> TimerTask.ACTIVITY_SCHEDULE_TO_START;
            case START_TO_CLOSE -> TimerTask.ACTIVITY_START_TO_CLOSE;
            case RETRY -> TimerTask.ACTIVITY_RETRY;
            case WORKFLOW_TASK_TIMEOUT -> TimerTask.WORKFLOW_TASK_TIMEOUT;
            case WORKFLOW_TASK_RETRY -> TimerTask.WORKFLOW_TASK_RETRY;
        };
    }

    /** One workflow brought to the point where a timer of this kind is due; the virtual clock is already past it. */
    private static Armed arm(Kind kind) throws Exception {
        SimCluster c = Clusters.get(1, 1);
        c.reset(1);
        var wf = c.server(0).workflows();
        Plan plan = kind == Kind.USER
                ? new Plan(List.of(new Plan.Step(true, 3, 0, 0, List.of())))
                : new Plan(List.of(new Plan.Step(false, 0, 3, 10, List.of(Plan.Behavior.FAIL, Plan.Behavior.OK, Plan.Behavior.OK))));
        var run = wf.start(new StartWorkflowRequest("double-fire", SimWorkflow.TYPE, SimWorkflow.TASK_QUEUE,
                DweJson.mapper().valueToTree(plan.input()), null, null));
        var wt = wf.pollWorkflowTask(POLL).orElseThrow();
        if (kind == Kind.WORKFLOW_TASK_TIMEOUT) {
            c.advanceAll(Duration.ofSeconds(11));
        } else if (kind == Kind.WORKFLOW_TASK_RETRY) {
            wf.failWorkflowTask(new RespondWorkflowTaskFailedRequest(wt.taskToken(), new Failure("SimFailure", "planned", "")));
            c.advanceAll(Duration.ofSeconds(61));
        } else {
            wf.completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(wt.taskToken(),
                    WorkflowReplayer.replay(DEFINITION, wt.taskToken().runId(), wt.history())));
            switch (kind) {
                case USER -> c.advanceAll(Duration.ofSeconds(4));
                case SCHEDULE_TO_START -> c.advanceAll(Duration.ofDays(2));
                case START_TO_CLOSE -> {
                    wf.pollActivityTask(POLL).orElseThrow();
                    c.advanceAll(Duration.ofSeconds(11));
                }
                case RETRY -> {
                    var act = wf.pollActivityTask(POLL).orElseThrow();
                    wf.failActivityTask(new RespondActivityTaskFailedRequest(act.taskToken(), new Failure("SimFailure", "planned", "")));
                    c.advanceAll(Duration.ofSeconds(31));
                }
                default -> throw new IllegalStateException();
            }
        }
        TimerTask timer = c.server(0).history().loadTimers(0).stream()
                .filter(t -> t.kind() == kindCode(kind) && t.runId().equals(run.runId()))
                .findFirst().orElseThrow(() -> new AssertionError("no " + kind + " timer row; rows=" + c.server(0).history().loadTimers(0)));
        assertThat(timer.fireAt()).as("the timer is due").isBeforeOrEqualTo(c.server(0).now());
        return new Armed(c, run.runId(), timer);
    }

    /** What the database holds for the run, minus task ids (a second firing may burn ids, which proves nothing). */
    private static String shape(Armed a) {
        Snapshot s = Snapshot.load(a.cluster().dataSource());
        List<String> timers = new ArrayList<>();
        s.timers().forEach(t -> timers.add(t.kind() + "/" + t.startedEventId() + "/" + t.attempt() + "@" + t.fireAt()));
        List<String> transfers = new ArrayList<>();
        s.transfers().forEach(t -> transfers.add(t.kind() + "/" + t.scheduledEventId()));
        timers.sort(Comparator.naturalOrder());
        transfers.sort(Comparator.naturalOrder());
        var rows = new org.springframework.jdbc.core.JdbcTemplate(a.cluster().dataSource()).queryForList(
                "SELECT state, next_event_id, wt_failures FROM workflow_executions WHERE run_id = ?", a.runId());
        return "events=" + s.eventsOf(a.runId()) + "\nrow=" + rows + "\ntimers=" + timers + "\ntransfers=" + transfers;
    }

    private static boolean harmless(Throwable t) {
        return t instanceof TimerGoneException || t instanceof HistoryConflictException;
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void aTimerFiredASecondTimeChangesNothing(Kind kind) throws Exception {
        Armed a = arm(kind);
        var service = a.cluster().server(0).timerService();
        service.fire(a.timer());
        String once = shape(a);
        try {
            service.fire(a.timer());
        } catch (RuntimeException second) {
            assertThat(harmless(second)).as("the second firing may only find its row gone: " + second).isTrue();
        }
        assertThat(shape(a)).as(kind + " fired twice in sequence").isEqualTo(once);
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void aTimerFiredByTwoThreadsAtOnceLeavesWhatOneFiringLeaves(Kind kind) throws Exception {
        Armed reference = arm(kind);
        reference.cluster().server(0).timerService().fire(reference.timer());
        String once = shape(reference);

        Armed a = arm(kind); // the same seed, so the same ids: the same situation again
        var service = a.cluster().server(0).timerService();
        CyclicBarrier together = new CyclicBarrier(2);
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Thread t = new Thread(() -> {
                try {
                    together.await();
                    service.fire(a.timer());
                } catch (Throwable e) {
                    errors.add(e);
                }
            });
            threads.add(t);
            t.start();
        }
        for (Thread t : threads) {
            t.join();
        }
        errors.forEach(e -> assertThat(harmless(e)).as("only a gone row or a lost race is allowed: " + e).isTrue());
        try {
            service.fire(a.timer()); // what the processor's retry would do after a lost race
        } catch (RuntimeException again) {
            assertThat(harmless(again)).as(again.toString()).isTrue();
        }
        assertThat(shape(a)).as(kind + " fired by two threads at once").isEqualTo(once);
    }
}
