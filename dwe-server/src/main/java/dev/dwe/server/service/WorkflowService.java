package dev.dwe.server.service;

import dev.dwe.common.Failure;
import dev.dwe.common.RetryPolicy;
import dev.dwe.common.api.GetHistoryResponse;
import dev.dwe.common.api.PollActivityTaskResponse;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondActivityTaskFailedRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.RespondWorkflowTaskFailedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.api.StartWorkflowResponse;
import dev.dwe.common.api.TaskToken;
import dev.dwe.common.event.Event;
import dev.dwe.server.activity.RetryBackoff;
import dev.dwe.server.history.AppendRequest;
import dev.dwe.server.history.AppendResult;
import dev.dwe.server.history.ChangeResult;
import dev.dwe.server.history.CommandApplier;
import dev.dwe.server.history.ExecutionState;
import dev.dwe.server.history.HistoryConflictException;
import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.history.InvalidCommandException;
import dev.dwe.server.history.NewTimer;
import dev.dwe.server.history.NewTransferTask;
import dev.dwe.server.history.StartResult;
import dev.dwe.server.history.StateChange;
import dev.dwe.server.history.StateExtras;
import dev.dwe.server.history.TimerGoneException;
import dev.dwe.server.history.TimerSelector;
import dev.dwe.server.history.TimerTask;
import dev.dwe.server.history.TransferTask;
import dev.dwe.server.history.WorkflowTaskStatus;
import dev.dwe.server.matching.MatchingService;
import dev.dwe.server.shard.ShardContext;
import dev.dwe.server.shard.ShardManager;
import dev.dwe.server.shard.ShardNotOwnedException;
import dev.dwe.server.timer.TimerProcessor;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * The control loop of 01-architecture.md for one shard. Every history write goes through
 * {@link HistoryStore}; this class decides what to write, and pushes to matching and the timer
 * processor only after the write has committed. Activities live in {@link ActivityService}.
 *
 * <p>Workflow-task failure (invariant 6, ADR-018): a task that fails or times out is retried
 * forever with exponential backoff and never fails the run. Only the first consecutive failure
 * is appended to history; the count lives in {@code workflow_executions.wt_failures}, so a failing
 * run's history stops growing. A retry re-delivers the same task: no new Scheduled or Started.
 */
@Service
public class WorkflowService {

    private static final int CONFLICT_RETRIES = 5;

    private final HistoryStore history;
    private final MatchingService matching;
    private final ShardManager shards;
    private final TimerProcessor timers;
    private final ActivityService activities;
    private final Clock clock;
    private final dev.dwe.server.config.IdSource ids;
    private final Duration pollTimeout;
    private final Duration taskTimeout;
    private final RetryPolicy taskRetry;

    public WorkflowService(
            HistoryStore history,
            MatchingService matching,
            ShardManager shards,
            TimerProcessor timers,
            ActivityService activities,
            Clock clock,
            dev.dwe.server.config.IdSource ids,
            @Value("${dwe.matching.poll-timeout:30s}") Duration pollTimeout,
            @Value("${dwe.workflow-task.timeout:10s}") Duration taskTimeout,
            @Value("${dwe.workflow-task.retry-initial:1s}") Duration retryInitial,
            @Value("${dwe.workflow-task.retry-max:60s}") Duration retryMax) {
        this.history = history;
        this.matching = matching;
        this.shards = shards;
        this.timers = timers;
        this.activities = activities;
        this.clock = clock;
        this.ids = ids;
        this.pollTimeout = pollTimeout;
        this.taskTimeout = taskTimeout;
        this.taskRetry = new RetryPolicy(retryInitial, 2.0, retryMax, 0);
    }

    private void push(AppendResult r) {
        r.tasks().forEach(matching::push);
        r.timers().forEach(timers::schedule);
    }

    private void push(ChangeResult r) {
        r.tasks().forEach(matching::push);
        r.timers().forEach(timers::schedule);
    }

    public StartWorkflowResponse start(StartWorkflowRequest request) {
        ShardContext shard = shards.shardFor(request.workflowId());
        StartResult result = history.start(shard, request, ids.next(), clock.instant());
        result.tasks().forEach(matching::push);
        return new StartWorkflowResponse(result.runId(), result.started());
    }

    // ----------------------------------------------------------------- workflow tasks

    /** Long-polls. Empty means the poll timed out with nothing to do. */
    public Optional<PollWorkflowTaskResponse> pollWorkflowTask(PollTaskRequest request) throws InterruptedException {
        long deadline = System.nanoTime() + pollTimeout.toNanos();
        while (true) {
            Duration remaining = Duration.ofNanos(Math.max(0, deadline - System.nanoTime()));
            Optional<TransferTask> polled = matching.poll(TransferTask.WORKFLOW, request.taskQueue(), remaining);
            if (polled.isEmpty()) {
                return Optional.empty();
            }
            TransferTask task = polled.get();
            Optional<PollWorkflowTaskResponse> response;
            try {
                response = startWorkflowTask(task, request.workerId());
            } catch (ShardNotOwnedException lost) {
                continue; // the shard was relinquished while the task was queued: it is the new owner's now
            } finally {
                matching.release(task); // started, stale, or requeued: the scan may consider it again
            }
            if (response.isPresent()) {
                return response;
            }
        }
    }

    /**
     * Starts (or re-delivers) the task. Empty means the outbox row was stale and is dropped. The token
     * carries the delivery's attempt number, {@code wt_failures + 1}, so an answer from an earlier
     * delivery, or one that arrives while the task is in backoff, can be refused. The task goes back to
     * matching only if the start write itself failed: after the commit it is started and must not be
     * handed out again (its timeout timer recovers a delivery that never reached a worker).
     */
    private Optional<PollWorkflowTaskResponse> startWorkflowTask(TransferTask task, String workerId) {
        ShardContext shard = shards.shardFor(task.workflowId());
        for (int i = 0; i < CONFLICT_RETRIES; i++) {
            Optional<ExecutionState> loaded = history.loadExecution(task.shardId(), task.workflowId(), task.runId());
            if (loaded.isEmpty() || loaded.get().state() != ExecutionState.RUNNING) {
                return discardStale(shard, task);
            }
            ExecutionState state = loaded.get();
            WorkflowTaskStatus status = history.workflowTaskStatus(task.shardId(), task.workflowId(), task.runId());
            // Only the pending task is startable. A first delivery must not have been started already; a retry
            // re-delivers the one task that is failing.
            boolean retry = state.wtFailures() > 0;
            if (!status.pending() || status.scheduledEventId() != task.scheduledEventId() || (!retry && status.started())) {
                return discardStale(shard, task);
            }
            int attempt = state.wtFailures() + 1;
            Instant now = clock.instant();
            Instant at = state.eventTime(now); // recorded time (ADR-030); timers below stay on the raw clock
            StateExtras extras = StateExtras.none().withNewTimers(new NewTimer(
                    TimerTask.WORKFLOW_TASK_TIMEOUT, now.plus(taskTimeout), task.scheduledEventId(), attempt));
            Object written;
            try {
                written = retry
                        ? history.change(shard, new StateChange(task.workflowId(), task.runId(), state.nextEventId(),
                                List.of(), List.of(task.taskId()), extras.withWtFailures(state.wtFailures(), state.wtFailures())))
                        : history.append(shard, new AppendRequest(task.workflowId(), task.runId(), state.nextEventId(),
                                List.of(new Event.WorkflowTaskStarted(
                                        state.nextEventId(), at, task.scheduledEventId(), workerId)),
                                List.of(), List.of(task.taskId()), null, extras));
            } catch (HistoryConflictException moved) {
                continue; // an event landed first (a completed activity, say): look again
            } catch (RuntimeException e) {
                matching.push(task); // it left matching before its start was written: do not lose it with this poll
                throw e;
            }
            if (written instanceof ChangeResult c) {
                push(c);
            } else {
                push((AppendResult) written);
            }
            List<Event> events = history.readHistory(task.shardId(), task.workflowId(), task.runId());
            return Optional.of(new PollWorkflowTaskResponse(
                    new TaskToken(task.shardId(), task.workflowId(), task.runId(), task.scheduledEventId(), attempt),
                    state.workflowType(), events));
        }
        matching.push(task);
        throw new IllegalStateException("history kept moving while workflow task " + task.scheduledEventId() + " was started");
    }

    public void completeWorkflowTask(RespondWorkflowTaskCompletedRequest request) {
        TaskToken token = request.taskToken();
        ShardContext shard = shards.shardFor(token.workflowId());
        InFlight inFlight = loadInFlight(token);
        ExecutionState state = inFlight.state();
        long next = state.nextEventId();
        Instant now = clock.instant();
        Instant at = state.eventTime(now); // recorded time (ADR-030); timers stay on the raw clock
        CommandApplier.Applied applied;
        try {
            applied = CommandApplier.apply(request.commands(), state, next + 1, now, at);
        } catch (InvalidCommandException invalid) {
            // Invariant 5: nothing from a bad batch is appended. The task fails and is retried.
            try {
                recordFailure(shard, state, token.scheduledEventId(), new Failure("InvalidCommand", invalid.getMessage(), ""), null);
            } catch (HistoryConflictException moved) {
                throw new StaleTaskException("history moved while the workflow task failure was being recorded");
            }
            throw invalid;
        }
        List<Event> toAppend = new ArrayList<>();
        toAppend.add(new Event.WorkflowTaskCompleted(next, at, token.scheduledEventId()));
        toAppend.addAll(applied.events());
        List<NewTransferTask> newTasks = new ArrayList<>(applied.newTasks());
        // Events that arrived after this task's Started event (and are not its own failure record) were not seen
        // by the worker: schedule the task that will see them, in this same transaction (ADR-021).
        long arrived = next - inFlight.startedEventId() - 1 - (state.wtFailures() > 0 ? 1 : 0);
        if (arrived > 0 && applied.newState() == null) {
            long id = next + toAppend.size();
            toAppend.add(new Event.WorkflowTaskScheduled(id, at, state.taskQueue()));
            newTasks.add(new NewTransferTask(TransferTask.WORKFLOW, id, state.taskQueue()));
        }
        StateExtras extras = applied.extras()
                .plus(StateExtras.none().withCancelTimers(new TimerSelector(TimerTask.WORKFLOW_TASK_TIMEOUT, token.scheduledEventId()))
                        .withWtFailures(state.wtFailures(), 0));
        try {
            push(history.append(shard, new AppendRequest(token.workflowId(), token.runId(), next,
                    toAppend, newTasks, List.of(), applied.newState(), extras)));
        } catch (HistoryConflictException moved) {
            throw new StaleTaskException("history moved while the workflow task was being answered");
        }
    }

    public void failWorkflowTask(RespondWorkflowTaskFailedRequest request) {
        TaskToken token = request.taskToken();
        ShardContext shard = shards.shardFor(token.workflowId());
        ExecutionState state = loadInFlight(token).state();
        try {
            recordFailure(shard, state, token.scheduledEventId(), request.failure(), null);
        } catch (HistoryConflictException moved) {
            throw new StaleTaskException("history moved while the workflow task failure was being recorded");
        }
    }

    private record InFlight(ExecutionState state, long startedEventId) {}

    /** The token's task must be the pending one, started, with this delivery's attempt number. */
    private InFlight loadInFlight(TaskToken token) {
        ExecutionState state = history.loadExecution(token.shardId(), token.workflowId(), token.runId())
                .orElseThrow(() -> new StaleTaskException("run " + token.runId() + " does not exist"));
        WorkflowTaskStatus status = history.workflowTaskStatus(token.shardId(), token.workflowId(), token.runId());
        if (state.state() != ExecutionState.RUNNING || !status.pending() || !status.started()
                || status.scheduledEventId() != token.scheduledEventId()) {
            throw new StaleTaskException("workflow task " + token.scheduledEventId() + " is not the task in flight");
        }
        // The delivery in flight is attempt wt_failures + 1. An earlier delivery's worker (timed out, then
        // redelivered) and any answer while the task is in backoff carry an older number.
        if (token.attempt() != state.wtFailures() + 1) {
            throw new StaleTaskException("workflow task " + token.scheduledEventId() + " attempt " + token.attempt()
                    + " is not the delivery in flight (attempt " + (state.wtFailures() + 1) + ")");
        }
        return new InFlight(state, status.startedEventId());
    }

    /**
     * The task failed ({@code failure} non-null) or timed out ({@code consumedTimerId} is the firing
     * timeout timer). The first consecutive failure is appended; later ones only move the counter.
     * The retry timer's delay is {@code initial * 2^(failures-1)}, capped.
     */
    private void recordFailure(ShardContext shard, ExecutionState state, long scheduledEventId, Failure failure, Long consumedTimerId) {
        int failures = state.wtFailures();
        Instant now = clock.instant();
        Instant at = state.eventTime(now); // recorded time (ADR-030); the retry timer below stays on the raw clock
        StateExtras extras = StateExtras.none()
                .withWtFailures(failures, failures + 1)
                .withNewTimers(new NewTimer(TimerTask.WORKFLOW_TASK_RETRY,
                        now.plus(RetryBackoff.delayAfter(taskRetry, failures + 1)), scheduledEventId, failures + 1));
        extras = consumedTimerId != null
                ? extras.withConsumedTimers(consumedTimerId)
                : extras.withCancelTimers(new TimerSelector(TimerTask.WORKFLOW_TASK_TIMEOUT, scheduledEventId));
        if (failures == 0) {
            Event event = failure != null
                    ? new Event.WorkflowTaskFailed(state.nextEventId(), at, scheduledEventId, failure)
                    : new Event.WorkflowTaskTimedOut(state.nextEventId(), at, scheduledEventId);
            push(history.append(shard, new AppendRequest(state.workflowId(), state.runId(), state.nextEventId(),
                    List.of(event), List.of(), List.of(), null, extras)));
        } else {
            push(history.change(shard, new StateChange(state.workflowId(), state.runId(), state.nextEventId(),
                    List.of(), List.of(), extras)));
        }
    }

    // ---------------------------------------------------------------- activities (facade)

    public Optional<PollActivityTaskResponse> pollActivityTask(PollTaskRequest request) throws InterruptedException {
        return activities.poll(request);
    }

    public void completeActivityTask(RespondActivityTaskCompletedRequest request) {
        activities.complete(request);
    }

    public void failActivityTask(RespondActivityTaskFailedRequest request) {
        activities.fail(request);
    }

    public GetHistoryResponse getHistory(String workflowId, UUID runId) {
        // a read takes no lease and no fence: any server serves it, whichever shard it is on
        return new GetHistoryResponse(history.readHistory(shards.shardIdOf(workflowId), workflowId, runId));
    }

    // ----------------------------------------------------------------------- timers

    /** WORKFLOW_TASK_TIMEOUT: the worker that took the task went silent. Handled like a failure. */
    void fireWorkflowTaskTimeout(TimerTask timer) {
        ShardContext shard = shards.shardFor(timer.workflowId());
        for (int i = 0; i < CONFLICT_RETRIES; i++) {
            Optional<ExecutionState> state = history.loadExecution(timer.shardId(), timer.workflowId(), timer.runId());
            if (state.isEmpty() || state.get().state() != ExecutionState.RUNNING) {
                discard(timer);
                return;
            }
            WorkflowTaskStatus status = history.workflowTaskStatus(timer.shardId(), timer.workflowId(), timer.runId());
            if (!status.pending() || !status.started() || status.scheduledEventId() != timer.startedEventId()
                    || timer.attempt() != state.get().wtFailures() + 1) {
                discard(timer); // a leftover of an earlier delivery, or of a task that already completed
                return;
            }
            try {
                recordFailure(shard, state.get(), timer.startedEventId(), null, timer.taskId());
                return;
            } catch (HistoryConflictException moved) {
                // reload and decide again
            } catch (TimerGoneException handled) {
                return;
            }
        }
        throw new IllegalStateException("history kept moving while workflow task timer " + timer.taskId() + " fired");
    }

    /** WORKFLOW_TASK_RETRY: the backoff is over; re-deliver the same task. */
    void fireWorkflowTaskRetry(TimerTask timer) {
        ShardContext shard = shards.shardFor(timer.workflowId());
        Optional<ExecutionState> state = history.loadExecution(timer.shardId(), timer.workflowId(), timer.runId());
        if (state.isEmpty() || state.get().state() != ExecutionState.RUNNING || state.get().wtFailures() == 0) {
            discard(timer);
            return;
        }
        try {
            push(history.change(shard, new StateChange(timer.workflowId(), timer.runId(), state.get().nextEventId(),
                    List.of(new NewTransferTask(TransferTask.WORKFLOW, timer.startedEventId(), state.get().taskQueue())),
                    List.of(), StateExtras.none().withConsumedTimers(timer.taskId())
                            .withWtFailures(state.get().wtFailures(), state.get().wtFailures()))));
        } catch (TimerGoneException handled) {
            return; // someone else already re-delivered it
        }
        // A HistoryConflictException propagates on purpose: the transaction rolled back, so the timer row is
        // intact, and the processor retries the handler after its delay. Deleting the row here would lose the retry.
    }

    /** USER_TIMER: record that it fired and wake the workflow. */
    void fireUserTimer(TimerTask timer) {
        ShardContext shard = shards.shardFor(timer.workflowId());
        for (int i = 0; i < CONFLICT_RETRIES; i++) {
            Optional<ExecutionState> state = history.loadExecution(timer.shardId(), timer.workflowId(), timer.runId());
            if (state.isEmpty() || state.get().state() != ExecutionState.RUNNING) {
                discard(timer);
                return;
            }
            Event started = history.readEvent(timer.shardId(), timer.workflowId(), timer.runId(), timer.startedEventId())
                    .orElseThrow(() -> new IllegalStateException("no TimerStarted at event " + timer.startedEventId()));
            long next = state.get().nextEventId();
            Instant at = state.get().eventTime(clock.instant()); // recorded time (ADR-030)
            List<Event> events = new ArrayList<>(List.of(new Event.TimerFired(next, at, ((Event.TimerStarted) started).timerId())));
            List<NewTransferTask> tasks = new ArrayList<>();
            WorkflowTaskScheduling.scheduleUnlessPending(history, state.get(), at, next, events, tasks);
            try {
                push(history.append(shard, new AppendRequest(timer.workflowId(), timer.runId(), next, events, tasks, List.of(), null,
                        StateExtras.none().withConsumedTimers(timer.taskId()))));
                return;
            } catch (HistoryConflictException moved) {
                // reload
            } catch (TimerGoneException handled) {
                return;
            }
        }
        throw new IllegalStateException("history kept moving while timer " + timer.taskId() + " fired");
    }

    /**
     * The outbox row names a task that is no longer startable. Delete it (fenced, one transaction), or the transfer scan
     * would find it again every pass for as long as the workflow runs.
     */
    private <T> Optional<T> discardStale(ShardContext shard, TransferTask task) {
        history.change(shard, new StateChange(task.workflowId(), task.runId(), null, List.of(), List.of(task.taskId()), StateExtras.none()));
        return Optional.empty();
    }

    private void discard(TimerTask timer) {
        try {
            history.change(shards.shardFor(timer.workflowId()), new StateChange(timer.workflowId(), timer.runId(), null,
                    List.of(), List.of(), StateExtras.none().withConsumedTimers(timer.taskId())));
        } catch (TimerGoneException alreadyGone) {
            // someone consumed it first: nothing to do
        }
    }
}
