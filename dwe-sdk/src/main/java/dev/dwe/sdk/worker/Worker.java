package dev.dwe.sdk.worker;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import dev.dwe.common.Failure;
import dev.dwe.common.api.RespondActivityTaskFailedRequest;
import dev.dwe.common.api.RespondWorkflowTaskFailedRequest;
import dev.dwe.sdk.Activity;
import dev.dwe.common.api.PollActivityTaskResponse;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.command.Command;
import dev.dwe.common.json.DweJson;
import dev.dwe.sdk.client.DweClient;
import dev.dwe.sdk.internal.WorkflowDefinition;
import dev.dwe.sdk.internal.WorkflowReplayer;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Two long-poll loops on two threads: workflow tasks (replay, then answer with commands) and
 * activity tasks (run the code, then answer with its result). A task the worker cannot or will not
 * answer (unknown type, code that throws, a replay that diverges from history) is reported as a
 * failure; the server decides what happens next: a workflow task is retried forever with backoff, an
 * activity attempt is retried per its policy. A worker that dies says nothing at all, and the
 * server's timeouts recover the task.
 */
public final class Worker implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger(Worker.class.getName());

    private record ActivityMethod(Object target, Method method) {}

    private final DweClient client;
    private final String taskQueue;
    private final String workerId;
    private final WorkerOptions options;
    private final Map<String, WorkflowDefinition> workflows = new HashMap<>();
    private final Map<String, ActivityMethod> activities = new HashMap<>();
    private volatile boolean running;

    public Worker(DweClient client, String taskQueue, String workerId, WorkerOptions options) {
        this.client = client;
        this.taskQueue = taskQueue;
        this.workerId = workerId;
        this.options = options;
    }

    public <I> Worker registerWorkflow(Class<I> workflowInterface, Supplier<? extends I> factory) {
        WorkflowDefinition definition = WorkflowDefinition.of(workflowInterface, factory);
        if (workflows.put(definition.name(), definition) != null) {
            throw new IllegalArgumentException("workflow type registered twice: " + definition.name());
        }
        return this;
    }

    /** Registers every method of every interface the object implements. Activity type = method name. */
    public Worker registerActivities(Object implementation) {
        for (Class<?> iface : implementation.getClass().getInterfaces()) {
            for (Method m : iface.getMethods()) {
                m.setAccessible(true);
                if (activities.put(m.getName(), new ActivityMethod(implementation, m)) != null) {
                    throw new IllegalArgumentException("activity type registered twice: " + m.getName());
                }
            }
        }
        return this;
    }

    /** One owner's pair of pollers. They stop themselves once the owner is no longer in the topology. */
    private static final class Owner {
        final DweClient client;
        volatile boolean stopped;
        Thread workflow;
        Thread activity;

        Owner(DweClient client) {
            this.client = client;
        }
    }

    private final Map<URI, Owner> owners = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicInteger reservedWorkflowTasks = new java.util.concurrent.atomic.AtomicInteger();
    private final Object topologyLock = new Object();
    private boolean refreshNow;
    private Thread topologyThread;

    public void start() {
        running = true;
        topologyThread = Thread.ofPlatform().daemon().name("dwe-topology-" + workerId).start(this::topologyLoop);
    }

    @Override
    public void close() {
        running = false;
        synchronized (topologyLock) {
            topologyLock.notifyAll();
        }
        List<Thread> threads = new java.util.ArrayList<>();
        threads.add(topologyThread);
        for (Owner o : owners.values()) {
            o.stopped = true;
            threads.add(o.workflow);
            threads.add(o.activity);
        }
        for (Thread t : threads) {
            if (t != null) {
                t.interrupt();
            }
        }
        for (Thread t : threads) {
            try {
                if (t != null) {
                    t.join(5000);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Re-read which servers own shards every {@code topologyRefresh}, or at once after a failed poll. */
    private void topologyLoop() {
        while (running) {
            refreshOwners();
            synchronized (topologyLock) {
                if (!refreshNow && running) {
                    try {
                        topologyLock.wait(options.topologyRefresh().toMillis());
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
                refreshNow = false;
            }
        }
    }

    private void nudgeTopology() {
        synchronized (topologyLock) {
            refreshNow = true;
            topologyLock.notifyAll();
        }
    }

    private void refreshOwners() {
        java.util.Set<URI> wanted = new java.util.HashSet<>();
        try {
            for (dev.dwe.common.api.TopologyResponse.Owner o : client.topology().owners()) {
                wanted.add(URI.create(o.address()));
            }
        } catch (RuntimeException e) {
            if (owners.isEmpty()) {
                // A server with no topology endpoint (or none reachable yet): it is the only server we know.
                wanted.add(client.base());
            } else {
                LOG.log(System.Logger.Level.WARNING, "topology read failed, keeping the owners already known: " + e);
                return;
            }
        }
        for (URI address : wanted) {
            owners.computeIfAbsent(address, a -> {
                Owner o = new Owner(client.at(a));
                o.workflow = Thread.ofPlatform().daemon().name("dwe-workflow-poller-" + workerId + "-" + a.getPort())
                        .start(() -> workflowLoop(o));
                o.activity = Thread.ofPlatform().daemon().name("dwe-activity-poller-" + workerId + "-" + a.getPort())
                        .start(() -> activityLoop(o));
                return o;
            });
        }
        owners.entrySet().removeIf(e -> {
            if (wanted.contains(e.getKey())) {
                return false;
            }
            e.getValue().stopped = true; // its pollers end after the poll they are in
            return true;
        });
    }

    /** True when this poll may be made: the worker-wide limit counts every task taken or being waited for. */
    private boolean reserveWorkflowPoll() {
        int max = options.maxWorkflowTasks();
        if (max == 0) {
            return true;
        }
        if (reservedWorkflowTasks.incrementAndGet() > max) {
            reservedWorkflowTasks.decrementAndGet();
            return false;
        }
        return true;
    }

    private void releaseWorkflowPoll() {
        if (options.maxWorkflowTasks() != 0) {
            reservedWorkflowTasks.decrementAndGet();
        }
    }

    private void workflowLoop(Owner owner) {
        while (running && !owner.stopped && reserveWorkflowPoll()) {
            boolean took = false;
            try {
                Optional<PollWorkflowTaskResponse> task = owner.client.pollWorkflowTask(new PollTaskRequest(taskQueue, workerId));
                if (task.isPresent()) {
                    took = true;
                    handleWorkflowTask(owner.client, task.get());
                }
            } catch (RuntimeException e) {
                if (!running) {
                    return;
                }
                LOG.log(System.Logger.Level.WARNING, "workflow poll failed: " + e);
                nudgeTopology();
                if (!pause()) {
                    return;
                }
            } finally {
                if (!took) {
                    releaseWorkflowPoll();
                }
            }
        }
    }

    private void activityLoop(Owner owner) {
        while (running && !owner.stopped) {
            try {
                Optional<PollActivityTaskResponse> task = owner.client.pollActivityTask(new PollTaskRequest(taskQueue, workerId));
                task.ifPresent(t -> handleActivityTask(owner.client, t));
            } catch (RuntimeException e) {
                if (!running) {
                    return;
                }
                LOG.log(System.Logger.Level.WARNING, "activity poll failed: " + e);
                nudgeTopology();
                if (!pause()) {
                    return;
                }
            }
        }
    }

    private boolean pause() {
        try {
            Thread.sleep(options.errorBackoff());
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void handleWorkflowTask(DweClient via, PollWorkflowTaskResponse task) {
        WorkflowDefinition definition = workflows.get(task.workflowType());
        if (definition == null) {
            reportWorkflowFailure(via, task, new Failure("UnknownWorkflowType",
                    "no workflow registered for type " + task.workflowType() + " on worker " + workerId, ""));
            return;
        }
        List<Command> commands;
        try {
            commands = WorkflowReplayer.replay(definition, task.taskToken().runId(), task.history());
        } catch (RuntimeException e) {
            // Invariant 5/6: a replay that fails, or a command that would not match history, never
            // reaches history. The task fails and the server retries it with backoff.
            Throwable cause = e instanceof dev.dwe.sdk.internal.WorkflowCodeException && e.getCause() != null ? e.getCause() : e;
            LOG.log(System.Logger.Level.ERROR, "workflow " + task.taskToken().workflowId() + " failed to replay: " + cause);
            reportWorkflowFailure(via, task, toFailure(cause));
            return;
        }
        try {
            via.completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(task.taskToken(), commands));
        } catch (RuntimeException e) {
            // 400 INVALID_COMMAND: the server has already failed the task itself. Anything else: the task times out.
            LOG.log(System.Logger.Level.WARNING, "could not answer workflow task: " + e);
        }
    }

    private void reportWorkflowFailure(DweClient via, PollWorkflowTaskResponse task, Failure failure) {
        try {
            via.failWorkflowTask(new RespondWorkflowTaskFailedRequest(task.taskToken(), failure));
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "could not report workflow task failure: " + e);
        }
    }

    private void handleActivityTask(DweClient via, PollActivityTaskResponse task) {
        ActivityMethod target = activities.get(task.activityType());
        if (target == null) {
            reportActivityFailure(via, task, new Failure("UnknownActivityType",
                    "no activity registered for type " + task.activityType() + " on worker " + workerId, ""));
            return;
        }
        AtomicReference<JsonNode> result = new AtomicReference<>();
        AtomicReference<RuntimeException> thrown = new AtomicReference<>();
        Activity.runWith(task.idempotencyKey(), task.attempt(), () -> {
            try {
                result.set(invoke(target, task.input()));
            } catch (RuntimeException e) {
                thrown.set(e);
            }
        });
        if (thrown.get() != null) {
            Throwable cause = thrown.get() instanceof IllegalStateException && thrown.get().getCause() != null
                    ? thrown.get().getCause() : thrown.get();
            LOG.log(System.Logger.Level.WARNING, "activity " + task.activityType() + " threw " + cause);
            reportActivityFailure(via, task, toFailure(cause));
            return;
        }
        try {
            via.completeActivityTask(new RespondActivityTaskCompletedRequest(task.taskToken(), result.get()));
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "could not report activity result: " + e);
        }
    }

    private void reportActivityFailure(DweClient via, PollActivityTaskResponse task, Failure failure) {
        try {
            via.failActivityTask(new RespondActivityTaskFailedRequest(task.taskToken(), failure));
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "could not report activity failure: " + e);
        }
    }

    private static Failure toFailure(Throwable t) {
        java.io.StringWriter trace = new java.io.StringWriter();
        t.printStackTrace(new java.io.PrintWriter(trace));
        String text = trace.toString();
        return new Failure(t.getClass().getName(), String.valueOf(t.getMessage()),
                text.length() > 4000 ? text.substring(0, 4000) : text);
    }

    private static JsonNode invoke(ActivityMethod target, JsonNode input) {
        try {
            Method m = target.method();
            Object result;
            if (m.getParameterCount() == 0) {
                result = m.invoke(target.target());
            } else {
                Object argument = DweJson.mapper().convertValue(
                        input, DweJson.mapper().getTypeFactory().constructType(m.getGenericParameterTypes()[0]));
                result = m.invoke(target.target(), argument);
            }
            return result == null ? NullNode.instance : DweJson.mapper().valueToTree(result);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
