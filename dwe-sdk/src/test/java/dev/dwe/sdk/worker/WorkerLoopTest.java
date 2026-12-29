package dev.dwe.sdk.worker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.PollActivityTaskResponse;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.TaskToken;
import dev.dwe.common.command.Command;
import dev.dwe.common.json.DweJson;
import dev.dwe.sdk.ActivityOptions;
import dev.dwe.sdk.Workflow;
import dev.dwe.sdk.WorkflowMethod;
import dev.dwe.sdk.client.DweClient;
import dev.dwe.sdk.internal.H;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** The worker's loops against a scripted server: poll, do the work, respond, and survive trouble. */
class WorkerLoopTest {

    record Order(String id) {}

    record Receipt(String chargeId) {}

    public interface Payments {
        Receipt charge(Order order);
    }

    public interface OrderWorkflow {
        @WorkflowMethod
        String placeOrder(Order order);
    }

    public static class OrderWorkflowImpl implements OrderWorkflow {
        @Override
        public String placeOrder(Order order) {
            return Workflow.newActivityStub(Payments.class, ActivityOptions.defaults()).charge(order).chargeId();
        }
    }

    public interface Swallower {
        @WorkflowMethod
        String swallow(Order order);
    }

    public static class SwallowerImpl implements Swallower {
        @Override
        public String swallow(Order order) {
            while (true) {
                try {
                    return Workflow.newActivityStub(Payments.class, ActivityOptions.defaults()).charge(order).chargeId();
                } catch (Throwable swallowed) {
                    // workflow bug: eats the signal that ends a replay
                }
            }
        }
    }

    static class PaymentsImpl implements Payments {
        final List<Order> charged = new CopyOnWriteArrayList<>();

        @Override
        public Receipt charge(Order order) {
            charged.add(order);
            return new Receipt("ch-" + order.id());
        }
    }

    private static final String WF_POLL = "/api/workflow-tasks/poll";
    private static final String WF_DONE = "/api/workflow-tasks/complete";
    private static final String ACT_POLL = "/api/activity-tasks/poll";
    private static final String ACT_DONE = "/api/activity-tasks/complete";
    private static final TaskToken TOKEN = new TaskToken(0, "order-1", UUID.fromString("11111111-2222-3333-4444-555555555555"), 2, 1);
    private static final WorkerOptions FAST = new WorkerOptions(0, Duration.ofMillis(50));

    private FakeServer server;
    private Worker worker;

    @BeforeEach
    void startFakeServer() throws Exception {
        server = new FakeServer();
    }

    @AfterEach
    void stop() {
        if (worker != null) {
            worker.close();
        }
        server.close();
    }

    private Worker newWorker(WorkerOptions options) {
        worker = new Worker(new DweClient(server.uri(), Duration.ofSeconds(5)), "orders", "worker-1", options);
        return worker;
    }

    private static PollWorkflowTaskResponse workflowTask(String type) {
        var history = new H().started(type, "orders", H.json(new Order("o-1"))).workflowTaskScheduled().workflowTaskStarted().build();
        return new PollWorkflowTaskResponse(TOKEN, type, history);
    }

    private static void await(BooleanSupplier condition, String what) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("timed out waiting for " + what);
            }
            Thread.sleep(10);
        }
    }

    @Test
    void aPolledWorkflowTaskIsReplayedAndItsCommandsAreSentBack() throws Exception {
        server.script(WF_POLL, FakeServer.Reply.ok(workflowTask("placeOrder")));
        newWorker(FAST).registerWorkflow(OrderWorkflow.class, OrderWorkflowImpl::new).start();

        await(() -> server.count(WF_DONE) == 1, "the workflow task completion");

        var sent = DweJson.mapper().readValue(server.bodies(WF_DONE).get(0), RespondWorkflowTaskCompletedRequest.class);
        assertEquals(TOKEN, sent.taskToken());
        assertEquals(1, sent.commands().size());
        var schedule = (Command.ScheduleActivityTask) sent.commands().get(0);
        assertEquals("charge", schedule.activityType());
        assertEquals(H.json(new Order("o-1")), schedule.input());
    }

    @Test
    void aPolledActivityTaskIsRunOnceAndItsResultIsSentBack() throws Exception {
        var impl = new PaymentsImpl();
        server.script(ACT_POLL, FakeServer.Reply.ok(new PollActivityTaskResponse(TOKEN, "charge", H.json(new Order("o-9")), "k", 1)));
        newWorker(FAST).registerActivities(impl).start();

        await(() -> server.count(ACT_DONE) == 1, "the activity completion");

        var sent = DweJson.mapper().readValue(server.bodies(ACT_DONE).get(0), RespondActivityTaskCompletedRequest.class);
        assertEquals(TOKEN, sent.taskToken());
        assertEquals(H.json(new Receipt("ch-o-9")), sent.result());
        assertEquals(List.of(new Order("o-9")), impl.charged);
    }

    /** The switch used by the worker-kill test to hold a worker between two workflow tasks. */
    @Test
    void maxWorkflowTasksStopsTheWorkflowPollerButNotTheActivityPoller() throws Exception {
        for (int i = 0; i < 5; i++) {
            server.script(WF_POLL, FakeServer.Reply.ok(workflowTask("placeOrder")));
        }
        newWorker(new WorkerOptions(1, Duration.ofMillis(50)))
                .registerWorkflow(OrderWorkflow.class, OrderWorkflowImpl::new).start();

        await(() -> server.count(WF_DONE) == 1, "the first task to be answered");
        int activityPollsBefore = server.count(ACT_POLL);
        Thread.sleep(400);

        assertEquals(1, server.count(WF_POLL), "the workflow poller must not poll again after its one task");
        assertEquals(1, server.count(WF_DONE));
        assertTrue(server.count(ACT_POLL) > activityPollsBefore, "the activity poller keeps polling");
    }

    @Test
    void aServerErrorIsRetriedAfterABackoffAndTheWorkerKeepsGoing() throws Exception {
        server.script(WF_POLL, FakeServer.Reply.error(), FakeServer.Reply.ok(workflowTask("placeOrder")));
        newWorker(FAST).registerWorkflow(OrderWorkflow.class, OrderWorkflowImpl::new).start();

        await(() -> server.count(WF_DONE) == 1, "the task after the error");

        assertTrue(server.count(WF_POLL) >= 2);
    }

    @Test
    void anUnknownWorkflowTypeSendsNothingAndThePollerCarriesOn() throws Exception {
        server.script(WF_POLL, FakeServer.Reply.ok(workflowTask("noSuchWorkflow")), FakeServer.Reply.ok(workflowTask("placeOrder")));
        newWorker(FAST).registerWorkflow(OrderWorkflow.class, OrderWorkflowImpl::new).start();

        await(() -> server.count(WF_DONE) == 1, "the known task");

        assertEquals(1, server.count(WF_DONE), "only the known type was answered");
    }

    @Test
    void anActivityThatThrowsSendsNoResultAndTheWorkerKeepsPolling() throws Exception {
        Payments exploding = order -> {
            throw new IllegalStateException("card declined");
        };
        server.script(ACT_POLL, FakeServer.Reply.ok(new PollActivityTaskResponse(TOKEN, "charge", H.json(new Order("o-1")), "k", 1)));
        newWorker(FAST).registerActivities(exploding).start();

        await(() -> server.count(ACT_POLL) >= 3, "polling to continue after the failure");

        assertEquals(0, server.count(ACT_DONE), "Phase 1 sends nothing for a failed activity: retries are Phase 2");
    }

    @Test
    void closeStopsBothPollers() throws Exception {
        newWorker(FAST).registerWorkflow(OrderWorkflow.class, OrderWorkflowImpl::new)
                .registerActivities(new PaymentsImpl()).start();
        await(() -> server.count(WF_POLL) > 0 && server.count(ACT_POLL) > 0, "both pollers to start");

        worker.close();
        int wf = server.count(WF_POLL);
        int act = server.count(ACT_POLL);
        Thread.sleep(300);

        assertEquals(wf, server.count(WF_POLL));
        assertEquals(act, server.count(ACT_POLL));
    }

    @Test
    @Timeout(value = 20, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void aWorkflowThatSwallowsThrowableDoesNotStopTheWorkerAnsweringTheNextTask() throws Exception {
        server.script(WF_POLL, FakeServer.Reply.ok(workflowTask("swallow")), FakeServer.Reply.ok(workflowTask("placeOrder")));
        newWorker(FAST)
                .registerWorkflow(Swallower.class, SwallowerImpl::new)
                .registerWorkflow(OrderWorkflow.class, OrderWorkflowImpl::new)
                .start();

        await(() -> server.count(WF_DONE) == 2, "both tasks to be answered");
    }
}
