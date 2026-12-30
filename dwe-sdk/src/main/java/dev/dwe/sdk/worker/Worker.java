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
    private Thread workflowThread;
    private Thread activityThread;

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

    public void start() {
        running = true;
        workflowThread = Thread.ofPlatform().daemon().name("dwe-workflow-poller-" + workerId).start(this::workflowLoop);
        activityThread = Thread.ofPlatform().daemon().name("dwe-activity-poller-" + workerId).start(this::activityLoop);
    }

    @Override
    public void close() {
        running = false;
        for (Thread t : new Thread[] {workflowThread, activityThread}) {
            if (t != null) {
                t.interrupt();
            }
        }
        for (Thread t : new Thread[] {workflowThread, activityThread}) {
            try {
                if (t != null) {
                    t.join(5000);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void workflowLoop() {
        int taken = 0;
        while (running && (options.maxWorkflowTasks() == 0 || taken < options.maxWorkflowTasks())) {
            try {
                Optional<PollWorkflowTaskResponse> task = client.pollWorkflowTask(new PollTaskRequest(taskQueue, workerId));
                if (task.isPresent()) {
                    taken++;
                    handleWorkflowTask(task.get());
                }
            } catch (RuntimeException e) {
                if (!running) {
                    return;
                }
                LOG.log(System.Logger.Level.WARNING, "workflow poll failed: " + e);
                if (!pause()) {
                    return;
                }
            }
        }
    }

    private void activityLoop() {
        while (running) {
            try {
                Optional<PollActivityTaskResponse> task = client.pollActivityTask(new PollTaskRequest(taskQueue, workerId));
                task.ifPresent(this::handleActivityTask);
            } catch (RuntimeException e) {
                if (!running) {
                    return;
                }
                LOG.log(System.Logger.Level.WARNING, "activity poll failed: " + e);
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

    private void handleWorkflowTask(PollWorkflowTaskResponse task) {
        WorkflowDefinition definition = workflows.get(task.workflowType());
        if (definition == null) {
            reportWorkflowFailure(task, new Failure("UnknownWorkflowType",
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
            reportWorkflowFailure(task, toFailure(cause));
            return;
        }
        try {
            client.completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(task.taskToken(), commands));
        } catch (RuntimeException e) {
            // 400 INVALID_COMMAND: the server has already failed the task itself. Anything else: the task times out.
            LOG.log(System.Logger.Level.WARNING, "could not answer workflow task: " + e);
        }
    }

    private void reportWorkflowFailure(PollWorkflowTaskResponse task, Failure failure) {
        try {
            client.failWorkflowTask(new RespondWorkflowTaskFailedRequest(task.taskToken(), failure));
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "could not report workflow task failure: " + e);
        }
    }

    private void handleActivityTask(PollActivityTaskResponse task) {
        ActivityMethod target = activities.get(task.activityType());
        if (target == null) {
            reportActivityFailure(task, new Failure("UnknownActivityType",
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
            reportActivityFailure(task, toFailure(cause));
            return;
        }
        try {
            client.completeActivityTask(new RespondActivityTaskCompletedRequest(task.taskToken(), result.get()));
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "could not report activity result: " + e);
        }
    }

    private void reportActivityFailure(PollActivityTaskResponse task, Failure failure) {
        try {
            client.failActivityTask(new RespondActivityTaskFailedRequest(task.taskToken(), failure));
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
