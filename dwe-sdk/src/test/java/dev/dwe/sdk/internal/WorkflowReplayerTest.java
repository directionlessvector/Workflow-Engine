package dev.dwe.sdk.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.sdk.ActivityOptions;
import dev.dwe.sdk.Workflow;
import dev.dwe.sdk.WorkflowMethod;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Invariant 1 in action: the workflow is a function of its history, replayed from the top each task. */
class WorkflowReplayerTest {

    public record Order(String id, int cents) {}

    record Receipt(String chargeId) {}

    record Reservation(String reservationId) {}

    record Outcome(String orderId, String chargeId, String reservationId) {}

    interface Payments {
        Receipt charge(Order order);
    }

    interface Inventory {
        Reservation reserve(Order order);
    }

    interface OrderWorkflow {
        @WorkflowMethod
        Outcome placeOrder(Order order);
    }

    static final AtomicBoolean UNWOUND = new AtomicBoolean();

    static class OrderWorkflowImpl implements OrderWorkflow {
        @Override
        public Outcome placeOrder(Order order) {
            try {
                Receipt receipt = Workflow.newActivityStub(Payments.class, ActivityOptions.defaults()).charge(order);
                Reservation reservation = Workflow.newActivityStub(Inventory.class, ActivityOptions.defaults()).reserve(order);
                return new Outcome(order.id(), receipt.chargeId(), reservation.reservationId());
            } finally {
                UNWOUND.set(true);
            }
        }
    }

    interface Broken {
        @WorkflowMethod
        String run();
    }

    static class BrokenImpl implements Broken {
        @Override
        public String run() {
            throw new IllegalStateException("workflow bug");
        }
    }

    public interface Stubborn {
        @WorkflowMethod
        String run(Order order);
    }

    /** Retries a failing call forever, swallowing everything, including the signal that ends a replay. */
    public static class StubbornImpl implements Stubborn {
        @Override
        public String run(Order order) {
            while (true) {
                try {
                    return Workflow.newActivityStub(Payments.class, ActivityOptions.defaults()).charge(order).chargeId();
                } catch (Throwable swallowed) {
                    // workflow bug
                }
            }
        }
    }

    private static final Order ORDER = new Order("o-1", 4999);
    private final WorkflowDefinition definition = WorkflowDefinition.of(OrderWorkflow.class, OrderWorkflowImpl::new);

    private H firstTask() {
        return new H().started("placeOrder", "orders", H.json(ORDER)).workflowTaskScheduled().workflowTaskStarted();
    }

    /** History at the start of the task that follows charge completing. */
    private List<Event> afterCharge() {
        H h = firstTask().workflowTaskCompleted();
        long charge = h.activityScheduled("charge", H.json(ORDER));
        h.activityStarted(charge).activityCompleted(charge, H.json(new Receipt("ch-1")));
        return h.workflowTaskScheduled().workflowTaskStarted().build();
    }

    @Test
    void theDefinitionIsNamedAfterTheWorkflowMethod() {
        assertEquals("placeOrder", definition.name());
    }

    @Test
    void theFirstTaskSchedulesChargeAndNothingElse() {
        var commands = WorkflowReplayer.replay(definition, firstTask().build());

        assertEquals(1, commands.size());
        var schedule = (Command.ScheduleActivityTask) commands.get(0);
        assertEquals("charge", schedule.activityType());
        assertEquals(H.json(ORDER), schedule.input());
    }

    @Test
    void afterChargeCompletedOnlyReserveIsScheduledAndChargeIsNeverRepeated() {
        var commands = WorkflowReplayer.replay(definition, afterCharge());

        assertEquals(1, commands.size());
        assertEquals("reserve", ((Command.ScheduleActivityTask) commands.get(0)).activityType());
    }

    @Test
    void whenBothActivitiesCompletedTheWorkflowCompletesWithTheResultBuiltFromThem() {
        H h = firstTask().workflowTaskCompleted();
        long charge = h.activityScheduled("charge", H.json(ORDER));
        h.activityStarted(charge).activityCompleted(charge, H.json(new Receipt("ch-1")));
        h.workflowTaskScheduled().workflowTaskStarted().workflowTaskCompleted();
        long reserve = h.activityScheduled("reserve", H.json(ORDER));
        h.activityStarted(reserve).activityCompleted(reserve, H.json(new Reservation("rs-1")));
        h.workflowTaskScheduled().workflowTaskStarted();

        var commands = WorkflowReplayer.replay(definition, h.build());

        assertEquals(List.of(new Command.CompleteWorkflowExecution(H.json(new Outcome("o-1", "ch-1", "rs-1")))), commands);
    }

    @Test
    void anActivityScheduledButNotYetCompletedProducesNoCommands() {
        H h = firstTask().workflowTaskCompleted();
        h.activityScheduled("charge", H.json(ORDER));
        h.workflowTaskScheduled().workflowTaskStarted();

        assertTrue(WorkflowReplayer.replay(definition, h.build()).isEmpty());
    }

    @Test
    void replayingTheSameHistoryAlwaysGivesTheSameCommands() {
        var history = afterCharge();

        assertEquals(WorkflowReplayer.replay(definition, history), WorkflowReplayer.replay(definition, history));
    }

    @Test
    void theBlockedWorkflowThreadIsUnwoundSoNothingLeaksBetweenTasks() {
        UNWOUND.set(false);

        WorkflowReplayer.replay(definition, firstTask().build());

        assertTrue(UNWOUND.get(), "the workflow's finally block ran when the replay ended");
    }

    @Test
    void aWorkflowThatThrowsSurfacesAsAWorkflowCodeFailure() {
        var broken = WorkflowDefinition.of(Broken.class, BrokenImpl::new);
        var history = new H().started("run", "orders", H.json(null)).workflowTaskScheduled().workflowTaskStarted().build();

        var e = assertThrows(WorkflowCodeException.class, () -> WorkflowReplayer.replay(broken, history));

        assertTrue(e.getCause() instanceof IllegalStateException);
    }

    @Test
    void aHistoryWithoutAStartedEventCannotBeReplayed() {
        assertThrows(IllegalArgumentException.class, () -> WorkflowReplayer.replay(definition, List.of()));
    }

    @Test
    void aWorkflowInterfaceNeedsExactlyOneWorkflowMethod() {
        interface None {
            String run();
        }
        assertThrows(IllegalArgumentException.class, () -> WorkflowDefinition.of(None.class, () -> () -> "x"));
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void aWorkflowThatSwallowsThrowableAroundAnActivityCallStillReplaysToItsOneCommand() {
        var stubborn = WorkflowDefinition.of(Stubborn.class, StubbornImpl::new);
        var history = new H().started("run", "orders", H.json(ORDER)).workflowTaskScheduled().workflowTaskStarted().build();

        var commands = WorkflowReplayer.replay(stubborn, history);

        assertEquals(1, commands.size(), "the swallowed unwind must not add a second schedule command");
        assertEquals("charge", ((Command.ScheduleActivityTask) commands.get(0)).activityType());
    }
}
