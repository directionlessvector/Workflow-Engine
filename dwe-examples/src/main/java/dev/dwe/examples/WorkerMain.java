package dev.dwe.examples;

import dev.dwe.examples.fulfilment.FulfilmentActivitiesImpl;
import dev.dwe.examples.fulfilment.FulfilmentWorkflow;
import dev.dwe.examples.fulfilment.FulfilmentWorkflowImpl;
import dev.dwe.examples.order.InventoryActivitiesImpl;
import dev.dwe.examples.order.OrderWorkflow;
import dev.dwe.examples.order.OrderWorkflowImpl;
import dev.dwe.examples.order.PaymentActivitiesImpl;
import dev.dwe.examples.scenario.ScenarioActivitiesImpl;
import dev.dwe.examples.scenario.ScenarioWorkflow;
import dev.dwe.examples.scenario.ScenarioWorkflowImpl;
import dev.dwe.sdk.client.DweClient;
import dev.dwe.sdk.worker.Worker;
import dev.dwe.sdk.worker.WorkerOptions;
import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * Runs one worker for the order demo.
 *
 * <pre>
 * --server=http://localhost:8080   the workflow server
 * --downstream=http://localhost:9000   what the charge and reserve activities call
 * --task-queue=orders --worker-id=w1
 * --max-workflow-tasks=N           stop polling for workflow tasks after N (0 = never)
 * --broken=true                    run the scenario workflow's "fixable" behaviour with its bug
 * </pre>
 *
 * {@code --max-workflow-tasks} is the switch that holds a worker between two workflow tasks. The
 * worker-kill test sets it to 1 so that, once charge has completed, this worker takes no further
 * workflow task and can be killed with nothing in flight.
 */
public final class WorkerMain {

    private WorkerMain() {}

    public static void main(String[] args) throws Exception {
        Map<String, String> flags = new HashMap<>();
        for (String arg : args) {
            if (!arg.startsWith("--") || !arg.contains("=")) {
                throw new IllegalArgumentException("expected --name=value, got " + arg);
            }
            flags.put(arg.substring(2, arg.indexOf('=')), arg.substring(arg.indexOf('=') + 1));
        }
        java.util.List<URI> seeds = java.util.Arrays.stream(require(flags, "server").split(",")).map(String::trim).map(URI::create).toList();
        URI downstream = URI.create(require(flags, "downstream"));
        WorkerOptions options = WorkerOptions.defaults()
                .withMaxWorkflowTasks(Integer.parseInt(flags.getOrDefault("max-workflow-tasks", "0")));

        Worker worker = new Worker(
                new DweClient(seeds, Duration.ofSeconds(60)),
                flags.getOrDefault("task-queue", "orders"),
                flags.getOrDefault("worker-id", "worker"),
                options);
        boolean broken = Boolean.parseBoolean(flags.getOrDefault("broken", "false"));
        worker.registerWorkflow(OrderWorkflow.class, OrderWorkflowImpl::new)
                .registerWorkflow(ScenarioWorkflow.class, () -> new ScenarioWorkflowImpl(broken))
                .registerWorkflow(FulfilmentWorkflow.class, FulfilmentWorkflowImpl::new)
                .registerActivities(new FulfilmentActivitiesImpl(downstream))
                .registerActivities(new ScenarioActivitiesImpl(downstream))
                .registerActivities(new PaymentActivitiesImpl(downstream))
                .registerActivities(new InventoryActivitiesImpl(downstream))
                .start();
        System.out.println("worker " + flags.getOrDefault("worker-id", "worker") + " started");
        Thread.currentThread().join();
    }

    private static String require(Map<String, String> flags, String name) {
        String value = flags.get(name);
        if (value == null) {
            throw new IllegalArgumentException("missing --" + name + "=...");
        }
        return value;
    }
}
