package dev.dwe.sdk.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.sdk.ActivityOptions;
import dev.dwe.sdk.Workflow;
import dev.dwe.sdk.internal.DeterministicExecutor.Coroutine;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * A stub call is either answered from history or recorded as an intent, never executed. The
 * second case blocks the workflow thread, which is how a workflow "waits" for an activity.
 */
class ActivityStubTest {

    record Order(String id, int cents) {}

    record Receipt(String chargeId) {}

    interface Payments {
        Receipt charge(Order order);

        void audit(String message);

        String ping();

        String twoArgs(String a, String b);
    }

    private static final ActivityOptions OPTIONS = ActivityOptions.defaults();
    private static final Order ORDER = new Order("o-1", 4999);

    /** Runs {@code body} as workflow code against {@code history}, until it finishes or blocks. */
    private static Coroutine run(WorkflowContext ctx, Consumer<Payments> body) {
        Coroutine co = DeterministicExecutor.spawn("test", () -> WorkflowContext.runWith(ctx, () -> {
            body.accept(Workflow.newActivityStub(Payments.class, OPTIONS));
        }));
        co.resume();
        return co;
    }

    private static List<Event> startedHistory() {
        return new H().started("placeOrder", "orders", H.json(ORDER)).workflowTaskScheduled().workflowTaskStarted().build();
    }

    @Test
    void aCallBeyondHistoryRecordsTheIntentAndBlocksTheWorkflow() {
        var ctx = WorkflowContext.fromHistory(startedHistory());
        AtomicReference<Receipt> result = new AtomicReference<>();

        Coroutine co = run(ctx, p -> result.set(p.charge(ORDER)));

        assertFalse(co.isDone(), "the workflow is waiting for the activity");
        assertNull(result.get());
        assertEquals(1, ctx.commands().size());
        var command = (Command.ScheduleActivityTask) ctx.commands().get(0);
        assertEquals("charge", command.activityType());
        assertEquals(H.json(ORDER), command.input());
        co.destroy();
    }

    @Test
    void aCallWhoseActivityCompletedInHistoryReturnsTheStoredResultAndRecordsNothing() {
        var h = new H().started("placeOrder", "orders", H.json(ORDER)).workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted();
        long scheduled = h.activityScheduled("charge", H.json(ORDER));
        h.activityStarted(scheduled).activityCompleted(scheduled, H.json(new Receipt("ch-1")));
        var ctx = WorkflowContext.fromHistory(h.build());
        AtomicReference<Receipt> result = new AtomicReference<>();

        Coroutine co = run(ctx, p -> result.set(p.charge(ORDER)));

        assertTrue(co.isDone(), "nothing to wait for");
        assertEquals(new Receipt("ch-1"), result.get());
        // The call re-emits the command it made last time; WorkflowReplayer matches it against history
        // and returns only commands beyond it (see WorkflowReplayerTest, NonDeterminismTest).
        assertEquals(1, ctx.commands().size());
        assertEquals("charge", ((Command.ScheduleActivityTask) ctx.commands().get(0)).activityType());
    }

    @Test
    void aCallWhoseActivityIsScheduledButNotYetCompletedBlocksWithoutRecordingAgain() {
        var h = new H().started("placeOrder", "orders", H.json(ORDER)).workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted();
        h.activityScheduled("charge", H.json(ORDER));
        var ctx = WorkflowContext.fromHistory(h.build());

        Coroutine co = run(ctx, p -> p.charge(ORDER));

        assertFalse(co.isDone());
        assertEquals(1, ctx.commands().size(), "re-emitted so the replayer can match it to the recorded one");
        co.destroy();
    }

    @Test
    void callsAreMatchedToHistoryInTheOrderTheCodeMakesThem() {
        var h = new H().started("placeOrder", "orders", H.json(ORDER)).workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted();
        long first = h.activityScheduled("charge", H.json(ORDER));
        h.activityStarted(first).activityCompleted(first, H.json(new Receipt("ch-1")));
        var ctx = WorkflowContext.fromHistory(h.build());
        AtomicReference<String> pong = new AtomicReference<>();

        Coroutine co = run(ctx, p -> {
            p.charge(ORDER);
            pong.set(p.ping());
        });

        assertFalse(co.isDone());
        assertNull(pong.get());
        assertEquals(2, ctx.commands().size(), "the recorded charge is re-emitted, then the new ping");
        assertEquals("ping", ((Command.ScheduleActivityTask) ctx.commands().get(1)).activityType());
        co.destroy();
    }

    @Test
    void aVoidActivityAndANoArgActivityRoundTrip() {
        var h = new H().started("w", "orders", NullNode.instance).workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted();
        long audit = h.activityScheduled("audit", TextNode.valueOf("hi"));
        h.activityStarted(audit).activityCompleted(audit, NullNode.instance);
        long ping = h.activityScheduled("ping", NullNode.instance);
        h.activityStarted(ping).activityCompleted(ping, TextNode.valueOf("pong"));
        var ctx = WorkflowContext.fromHistory(h.build());
        AtomicReference<String> pong = new AtomicReference<>();

        Coroutine co = run(ctx, p -> {
            p.audit("hi");
            pong.set(p.ping());
        });

        assertTrue(co.isDone());
        assertEquals("pong", pong.get());
    }

    @Test
    void optionsTravelWithTheCommand() {
        var ctx = WorkflowContext.fromHistory(startedHistory());
        var options = ActivityOptions.defaults().withTaskQueue("payments")
                .withTimeouts(Duration.ofSeconds(5), Duration.ofSeconds(20));
        Coroutine co = DeterministicExecutor.spawn("t", () -> WorkflowContext.runWith(ctx,
                () -> Workflow.newActivityStub(Payments.class, options).charge(ORDER)));

        co.resume();

        var command = (Command.ScheduleActivityTask) ctx.commands().get(0);
        assertEquals("payments", command.taskQueue());
        assertEquals(Duration.ofSeconds(5), command.timeouts().scheduleToStart());
        assertEquals(Duration.ofSeconds(20), command.timeouts().startToClose());
        co.destroy();
    }

    @Test
    void anActivityMethodWithTwoParametersIsRejectedBecauseThePayloadIsOneValue() {
        var ctx = WorkflowContext.fromHistory(startedHistory());
        Coroutine co = run(ctx, p -> p.twoArgs("a", "b"));

        assertTrue(co.isDone());
        assertTrue(co.failure() instanceof IllegalArgumentException, String.valueOf(co.failure()));
    }

    @Test
    void aStubCalledOutsideAWorkflowThreadFails() {
        Payments stub = Workflow.newActivityStub(Payments.class, OPTIONS);

        assertThrows(IllegalStateException.class, () -> stub.charge(ORDER));
    }

    @Test
    void stubsRefuseClassesBecauseTheyAreProxies() {
        assertThrows(IllegalArgumentException.class, () -> Workflow.newActivityStub(String.class, OPTIONS));
    }
}
