package dev.dwe.sdk.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.common.Failure;
import dev.dwe.common.command.Command;
import dev.dwe.sdk.ActivityFailure;
import dev.dwe.sdk.ActivityOptions;
import dev.dwe.sdk.Workflow;
import dev.dwe.sdk.WorkflowMethod;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Replay goes task by task: each workflow task is a round in which the same coroutine is resumed,
 * and workflow time is the time of that round's WorkflowTaskStarted event (invariant 7).
 */
class ReplayRoundsTest {

    public interface Steps {
        String first(String in);

        String second(String in);
    }

    public interface Clocked {
        @WorkflowMethod
        String run(String in);
    }

    static final List<Thread> THREADS = new CopyOnWriteArrayList<>();

    public static class ClockedImpl implements Clocked {
        @Override
        public String run(String in) {
            Steps steps = Workflow.newActivityStub(Steps.class, ActivityOptions.defaults());
            Instant a = Workflow.now();
            THREADS.add(Thread.currentThread());
            steps.first(in);
            Instant b = Workflow.now();
            THREADS.add(Thread.currentThread());
            return a + "|" + b;
        }
    }

    public interface Sleeper {
        @WorkflowMethod
        String run(String in);
    }

    public static class SleeperImpl implements Sleeper {
        @Override
        public String run(String in) {
            Workflow.sleep(Duration.ofSeconds(5));
            return "woke at " + Workflow.now();
        }
    }

    public interface Catcher {
        @WorkflowMethod
        String run(String in);
    }

    public static class CatcherImpl implements Catcher {
        @Override
        public String run(String in) {
            try {
                Workflow.newActivityStub(Steps.class, ActivityOptions.defaults()).first(in);
                return "ok";
            } catch (ActivityFailure e) {
                return e.failure().type() + ":" + e.failure().message();
            }
        }
    }

    public interface Uncaught {
        @WorkflowMethod
        String run(String in);
    }

    public static class UncaughtActivityFailureImpl implements Uncaught {
        @Override
        public String run(String in) {
            return Workflow.newActivityStub(Steps.class, ActivityOptions.defaults()).first(in);
        }
    }

    public static class ApplicationFailureImpl implements Uncaught {
        @Override
        public String run(String in) {
            throw new dev.dwe.sdk.ApplicationFailure("OutOfStock", "no widgets left");
        }
    }

    private static final Instant T1 = Instant.parse("2026-02-01T10:00:00Z");
    private static final Instant T2 = Instant.parse("2026-02-01T10:00:07Z");

    @BeforeEach
    void clear() {
        THREADS.clear();
    }

    @Test
    void nowIsTheStartTimeOfTheCurrentRoundsWorkflowTaskNotTheWallClock() {
        var def = WorkflowDefinition.of(Clocked.class, ClockedImpl::new);
        H h = new H().at(H.T0).started("run", "q", H.json("x")).workflowTaskScheduled().at(T1).workflowTaskStarted().workflowTaskCompleted();
        long first = h.activityScheduled("first", H.json("x"));
        h.at(T1.plusSeconds(1)).activityStarted(first).activityCompleted(first, H.json("r"));
        h.at(T2).workflowTaskScheduled().workflowTaskStarted();

        var commands = WorkflowReplayer.replay(def, h.build());

        assertEquals(List.of(new Command.CompleteWorkflowExecution(H.json(T1 + "|" + T2))), commands);
    }

    @Test
    void theSameCoroutineIsResumedAcrossRoundsNotRestarted() {
        var def = WorkflowDefinition.of(Clocked.class, ClockedImpl::new);
        H h = new H().started("run", "q", H.json("x")).workflowTaskScheduled().at(T1).workflowTaskStarted().workflowTaskCompleted();
        long first = h.activityScheduled("first", H.json("x"));
        h.activityStarted(first).activityCompleted(first, H.json("r")).at(T2).workflowTaskScheduled().workflowTaskStarted();

        WorkflowReplayer.replay(def, h.build());

        assertEquals(2, THREADS.size(), "the workflow ran its code once, not once per round");
        assertSame(THREADS.get(0), THREADS.get(1));
    }

    @Test
    void sleepBecomesAStartTimerCommandWithADeterministicId() {
        var def = WorkflowDefinition.of(Sleeper.class, SleeperImpl::new);
        var history = new H().started("run", "q", H.json("x")).workflowTaskScheduled().workflowTaskStarted().build();

        var commands = WorkflowReplayer.replay(def, history);

        assertEquals(List.of(new Command.StartTimer("t0", Duration.ofSeconds(5))), commands);
    }

    @Test
    void afterTheTimerFiresTheWorkflowWakesWithTheTimeOfTheTaskThatSawItFire() {
        var def = WorkflowDefinition.of(Sleeper.class, SleeperImpl::new);
        H h = new H().started("run", "q", H.json("x")).workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted()
                .timerStarted("t0", Duration.ofSeconds(5));
        h.at(T2).timerFired("t0").workflowTaskScheduled().workflowTaskStarted();

        var commands = WorkflowReplayer.replay(def, h.build());

        assertEquals(List.of(new Command.CompleteWorkflowExecution(H.json("woke at " + T2))), commands);
    }

    @Test
    void aTimerThatHasNotFiredYetLeavesTheWorkflowSleepingWithNoNewCommands() {
        var def = WorkflowDefinition.of(Sleeper.class, SleeperImpl::new);
        var history = new H().started("run", "q", H.json("x")).workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted()
                .timerStarted("t0", Duration.ofSeconds(5)).workflowTaskScheduled().workflowTaskStarted().build();

        assertTrue(WorkflowReplayer.replay(def, history).isEmpty());
    }

    @Test
    void aWorkflowTaskThatFailedIsNotARoundSoItsCommandsAreNotCountedTwice() {
        var def = WorkflowDefinition.of(Clocked.class, ClockedImpl::new);
        var history = new H().started("run", "q", H.json("x"))
                .workflowTaskScheduled().workflowTaskStarted().workflowTaskFailed()
                .workflowTaskScheduled().workflowTaskStarted().build();

        var commands = WorkflowReplayer.replay(def, history);

        assertEquals(1, commands.size());
        assertEquals("first", ((Command.ScheduleActivityTask) commands.get(0)).activityType());
    }

    @Test
    void aFailedActivityRaisesActivityFailureInWorkflowCodeCarryingTheOriginalCause() {
        var def = WorkflowDefinition.of(Catcher.class, CatcherImpl::new);
        H h = new H().started("run", "q", H.json("x")).workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted();
        long first = h.activityScheduled("first", H.json("x"));
        h.activityStarted(first).activityFailed(first, new Failure("CardDeclined", "insufficient funds", ""))
                .workflowTaskScheduled().workflowTaskStarted();

        var commands = WorkflowReplayer.replay(def, h.build());

        assertEquals(List.of(new Command.CompleteWorkflowExecution(H.json("CardDeclined:insufficient funds"))), commands);
    }

    private List<dev.dwe.common.event.Event> afterFailedActivity(Failure failure) {
        H h = new H().started("run", "q", H.json("x")).workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted();
        long first = h.activityScheduled("first", H.json("x"));
        h.activityStarted(first).activityFailed(first, failure).workflowTaskScheduled().workflowTaskStarted();
        return h.build();
    }

    @Test
    void anActivityFailureTheWorkflowDoesNotCatchFailsTheWorkflowWithTheOriginalCause() {
        var def = WorkflowDefinition.of(Uncaught.class, UncaughtActivityFailureImpl::new);
        var cause = new Failure("CardDeclined", "insufficient funds", "at Payments.charge");

        var commands = WorkflowReplayer.replay(def, afterFailedActivity(cause));

        assertEquals(List.of(new Command.FailWorkflowExecution(cause)), commands);
    }

    @Test
    void anExplicitApplicationFailureFailsTheWorkflowButAnyOtherExceptionFailsTheTask() {
        var def = WorkflowDefinition.of(Uncaught.class, ApplicationFailureImpl::new);
        var history = new H().started("run", "q", H.json("x")).workflowTaskScheduled().workflowTaskStarted().build();

        var commands = WorkflowReplayer.replay(def, history);

        assertEquals(1, commands.size());
        var fail = (Command.FailWorkflowExecution) commands.get(0);
        assertEquals("OutOfStock", fail.failure().type());
        assertEquals("no widgets left", fail.failure().message());
    }

    @Test
    void aRecordedWorkflowFailureIsMatchedNotReportedAsNonDeterminism() {
        var def = WorkflowDefinition.of(Uncaught.class, UncaughtActivityFailureImpl::new);
        var cause = new Failure("CardDeclined", "insufficient funds", "");
        H h = new H().started("run", "q", H.json("x")).workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted();
        long first = h.activityScheduled("first", H.json("x"));
        h.activityStarted(first).activityFailed(first, cause).workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted();
        h.workflowFailed(cause).workflowTaskScheduled().workflowTaskStarted();

        // The failure command matched what history recorded; what is wrong with this history is that a
        // task follows a closed run, and that is what the error must say.
        var e = org.junit.jupiter.api.Assertions.assertThrows(NonDeterminismException.class,
                () -> WorkflowReplayer.replay(def, h.build()));

        assertTrue(e.getMessage().contains("already finished"), e.getMessage());
    }

    @Test
    void aRecordedWorkflowFailureWithADifferentCauseIsNonDeterminism() {
        var def = WorkflowDefinition.of(Uncaught.class, UncaughtActivityFailureImpl::new);
        H h = new H().started("run", "q", H.json("x")).workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted();
        long first = h.activityScheduled("first", H.json("x"));
        h.activityStarted(first).activityFailed(first, new Failure("CardDeclined", "insufficient funds", ""))
                .workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted();
        h.workflowFailed(new Failure("SomethingElse", "different", "")).workflowTaskScheduled().workflowTaskStarted();

        var e = org.junit.jupiter.api.Assertions.assertThrows(NonDeterminismException.class,
                () -> WorkflowReplayer.replay(def, h.build()));

        assertTrue(!e.getMessage().contains("already finished"), e.getMessage());
    }
}
