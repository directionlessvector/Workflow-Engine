package dev.dwe.server.service;

import dev.dwe.common.Failure;
import dev.dwe.common.IdempotencyKey;
import dev.dwe.common.TimeoutType;
import dev.dwe.common.api.PollActivityTaskResponse;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondActivityTaskFailedRequest;
import dev.dwe.common.api.TaskToken;
import dev.dwe.common.event.Event;
import dev.dwe.server.activity.RetryBackoff;
import dev.dwe.server.history.ActivityConflictException;
import dev.dwe.server.history.ActivityRow;
import dev.dwe.server.history.ActivityTransition;
import dev.dwe.server.history.AppendRequest;
import dev.dwe.server.history.AppendResult;
import dev.dwe.server.history.ChangeResult;
import dev.dwe.server.history.ExecutionState;
import dev.dwe.server.history.HistoryConflictException;
import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.history.NewTimer;
import dev.dwe.server.history.NewTransferTask;
import dev.dwe.server.history.StateChange;
import dev.dwe.server.history.StateExtras;
import dev.dwe.server.history.TimerGoneException;
import dev.dwe.server.history.TimerSelector;
import dev.dwe.server.history.TimerTask;
import dev.dwe.server.history.TransferTask;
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
 * The activity state machine (ADR-018). Every transition is a compare-and-set on the activity row's
 * (state, attempt), in one fenced transaction with the timers and events that go with it, and the
 * first writer wins:
 * <pre>
 *   SCHEDULED --poll--> STARTED --complete/fail/timeout--> CLOSED          (final event appended)
 *                          |--fail/timeout, attempts left--> BACKOFF --retry timer--> SCHEDULED
 * </pre>
 * Retries append no history. {@code ActivityTaskStarted(attempt)} is appended together with the
 * final outcome, so a workflow sees one Scheduled, one Started and one outcome per activity.
 */
@Service
public class ActivityService {

    private static final int CONFLICT_RETRIES = 5;

    private final HistoryStore history;
    private final MatchingService matching;
    private final ShardManager shards;
    private final TimerProcessor timers;
    private final Clock clock;
    private final Duration pollTimeout;

    public ActivityService(
            HistoryStore history,
            MatchingService matching,
            ShardManager shards,
            TimerProcessor timers,
            Clock clock,
            @Value("${dwe.matching.poll-timeout:30s}") Duration pollTimeout) {
        this.history = history;
        this.matching = matching;
        this.shards = shards;
        this.timers = timers;
        this.clock = clock;
        this.pollTimeout = pollTimeout;
    }

    private void push(ChangeResult r) {
        r.tasks().forEach(matching::push);
        r.timers().forEach(timers::schedule);
    }

    private void push(AppendResult r) {
        r.tasks().forEach(matching::push);
        r.timers().forEach(timers::schedule);
    }

    private Event.ActivityTaskScheduled scheduledEvent(int shardId, String workflowId, UUID runId, long scheduledEventId) {
        return history.readEvent(shardId, workflowId, runId, scheduledEventId)
                .filter(Event.ActivityTaskScheduled.class::isInstance)
                .map(Event.ActivityTaskScheduled.class::cast)
                .orElseThrow(() -> new IllegalStateException("no ActivityTaskScheduled at event " + scheduledEventId));
    }

    // ------------------------------------------------------------------- poll

    public Optional<PollActivityTaskResponse> poll(PollTaskRequest request) throws InterruptedException {
        long deadline = System.nanoTime() + pollTimeout.toNanos();
        while (true) {
            Duration remaining = Duration.ofNanos(Math.max(0, deadline - System.nanoTime()));
            Optional<TransferTask> polled = matching.poll(TransferTask.ACTIVITY, request.taskQueue(), remaining);
            if (polled.isEmpty()) {
                return Optional.empty();
            }
            TransferTask task = polled.get();
            Optional<PollActivityTaskResponse> response;
            try {
                response = start(task, request.workerId());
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

    /** Takes the attempt: SCHEDULED to STARTED, outbox row deleted, start-to-close armed, one transaction. */
    private Optional<PollActivityTaskResponse> start(TransferTask task, String workerId) {
        ShardContext shard = shards.shardFor(task.workflowId());
        Optional<ExecutionState> state = history.loadExecution(task.shardId(), task.workflowId(), task.runId());
        Optional<ActivityRow> row = history.loadActivity(task.shardId(), task.workflowId(), task.runId(), task.scheduledEventId());
        if (state.isEmpty() || state.get().state() != ExecutionState.RUNNING || row.isEmpty()
                || row.get().state() != ActivityRow.SCHEDULED) {
            return discardStale(shard, task); // a stale outbox row: the activity moved on without it
        }
        Event.ActivityTaskScheduled scheduled =
                scheduledEvent(task.shardId(), task.workflowId(), task.runId(), task.scheduledEventId());
        Instant now = clock.instant();
        int attempt = row.get().attempt();
        StateExtras extras = StateExtras.none()
                .withTransitions(new ActivityTransition(
                        task.scheduledEventId(), ActivityRow.SCHEDULED, attempt, ActivityRow.STARTED, attempt, now, workerId))
                .withNewTimers(new NewTimer(TimerTask.ACTIVITY_START_TO_CLOSE,
                        now.plus(scheduled.timeouts().startToClose()), task.scheduledEventId(), attempt))
                .withCancelTimers(new TimerSelector(TimerTask.ACTIVITY_SCHEDULE_TO_START, task.scheduledEventId()));
        ChangeResult written;
        try {
            written = history.change(shard, new StateChange(
                    task.workflowId(), task.runId(), null, List.of(), List.of(task.taskId()), extras));
        } catch (ActivityConflictException lost) {
            return discardStale(shard, task);
        } catch (RuntimeException e) {
            matching.push(task); // it left matching before its start was written: do not lose it with this poll
            throw e;
        }
        push(written);
        return Optional.of(new PollActivityTaskResponse(
                new TaskToken(task.shardId(), task.workflowId(), task.runId(), task.scheduledEventId(), attempt),
                scheduled.activityType(), scheduled.input(),
                IdempotencyKey.of(task.runId(), task.scheduledEventId()), attempt));
    }

    // ----------------------------------------------------------- worker reports

    public void complete(RespondActivityTaskCompletedRequest request) {
        TaskToken token = request.taskToken();
        ShardContext shard = shards.shardFor(token.workflowId());
        for (int i = 0; i < CONFLICT_RETRIES; i++) {
            ExecutionState state = history.loadExecution(token.shardId(), token.workflowId(), token.runId())
                    .orElseThrow(() -> new StaleTaskException("run " + token.runId() + " does not exist"));
            ActivityRow row = requireAttempt(token);
            if (state.state() != ExecutionState.RUNNING) {
                throw new StaleTaskException("run " + token.runId() + " is closed");
            }
            long next = state.nextEventId();
            Instant startedAt = state.eventTime(row.startedAt());
            Instant at = later(startedAt, state.eventTime(clock.instant())); // recorded time (ADR-030): not before the Started event written with it
            List<Event> events = new ArrayList<>(List.of(startedEvent(next, row, token, startedAt),
                    new Event.ActivityTaskCompleted(next + 1, at, token.scheduledEventId(), request.result())));
            List<NewTransferTask> tasks = new ArrayList<>();
            WorkflowTaskScheduling.scheduleUnlessPending(history, state, at, next, events, tasks);
            try {
                push(history.append(shard, new AppendRequest(token.workflowId(), token.runId(), next, events, tasks, List.of(), null,
                        StateExtras.none()
                                .withTransitions(close(token))
                                .withCancelTimers(new TimerSelector(TimerTask.ACTIVITY_START_TO_CLOSE, token.scheduledEventId())))));
                return;
            } catch (HistoryConflictException moved) {
                // another write landed first: reload and look again
            } catch (ActivityConflictException lost) {
                throw new StaleTaskException("activity " + token.scheduledEventId() + " attempt " + token.attempt()
                        + " was decided by someone else first");
            }
        }
        throw new StaleTaskException("history kept moving while the activity was being completed");
    }

    public void fail(RespondActivityTaskFailedRequest request) {
        TaskToken token = request.taskToken();
        requireAttempt(token);
        endAttempt(token.workflowId(), token.runId(), token.scheduledEventId(), token.attempt(), request.failure(), null);
    }

    private ActivityRow requireAttempt(TaskToken token) {
        ActivityRow row = history.loadActivity(token.shardId(), token.workflowId(), token.runId(), token.scheduledEventId())
                .orElseThrow(() -> new StaleTaskException("activity " + token.scheduledEventId() + " does not exist"));
        if (row.state() != ActivityRow.STARTED || row.attempt() != token.attempt()) {
            throw new StaleTaskException("activity " + token.scheduledEventId() + " is not in flight at attempt " + token.attempt()
                    + " (it is at attempt " + row.attempt() + ", state " + row.state() + ")");
        }
        return row;
    }

    private static ActivityTransition close(TaskToken token) {
        return new ActivityTransition(token.scheduledEventId(), ActivityRow.STARTED, token.attempt(),
                ActivityRow.CLOSED, token.attempt(), null, null);
    }

    private static Instant later(Instant a, Instant b) {
        return b.isAfter(a) ? b : a;
    }

    /** The Started event is written late, from the row: its time is the row's started_at, but never before the run's last event (ADR-030). */
    private static Event.ActivityTaskStarted startedEvent(long eventId, ActivityRow row, TaskToken token, Instant time) {
        return new Event.ActivityTaskStarted(eventId, time, token.scheduledEventId(), token.attempt(),
                row.workerId() == null ? "unknown" : row.workerId());
    }

    // --------------------------------------------------- end of an attempt (failure or timeout)

    /**
     * An attempt ended without a result: the worker reported a failure ({@code failure} non-null) or
     * start-to-close expired ({@code consumedTimerId} is that timer). With attempts left this is a
     * pure state change (BACKOFF and a retry timer, no event); without, the final outcome is appended
     * with the Started event. Whichever transition reaches the row first wins; the other gets
     * {@link StaleTaskException}.
     */
    private void endAttempt(String workflowId, UUID runId, long scheduledEventId, int attempt, Failure failure, Long consumedTimerId) {
        ShardContext shard = shards.shardFor(workflowId);
        int shardId = shard.shardId();
        for (int i = 0; i < CONFLICT_RETRIES; i++) {
            ExecutionState state = history.loadExecution(shardId, workflowId, runId)
                    .orElseThrow(() -> new StaleTaskException("run " + runId + " does not exist"));
            ActivityRow row = history.loadActivity(shardId, workflowId, runId, scheduledEventId)
                    .orElseThrow(() -> new StaleTaskException("activity " + scheduledEventId + " does not exist"));
            if (state.state() != ExecutionState.RUNNING || row.state() != ActivityRow.STARTED || row.attempt() != attempt) {
                throw new StaleTaskException("activity " + scheduledEventId + " is not in flight at attempt " + attempt);
            }
            var policy = scheduledEvent(shardId, workflowId, runId, scheduledEventId).retryPolicy();
            Instant now = clock.instant();
            StateExtras timersOut = consumedTimerId != null
                    ? StateExtras.none().withConsumedTimers(consumedTimerId)
                    : StateExtras.none().withCancelTimers(new TimerSelector(TimerTask.ACTIVITY_START_TO_CLOSE, scheduledEventId));
            try {
                if (RetryBackoff.hasAttemptsLeft(policy, attempt)) {
                    Instant retryAt = now.plus(RetryBackoff.delayAfter(policy, attempt));
                    push(history.change(shard, new StateChange(workflowId, runId, null, List.of(), List.of(),
                            timersOut
                                    .withTransitions(new ActivityTransition(scheduledEventId, ActivityRow.STARTED, attempt,
                                            ActivityRow.BACKOFF, attempt + 1, null, null))
                                    .withNewTimers(new NewTimer(TimerTask.ACTIVITY_RETRY, retryAt, scheduledEventId, attempt + 1)))));
                } else {
                    long next = state.nextEventId();
                    Instant startedAt = state.eventTime(row.startedAt());
                    Instant at = later(startedAt, state.eventTime(now)); // recorded time (ADR-030); the retry timer above stays on the raw clock
                    Event outcome = failure != null
                            ? new Event.ActivityTaskFailed(next + 1, at, scheduledEventId, failure)
                            : new Event.ActivityTaskTimedOut(next + 1, at, scheduledEventId, TimeoutType.START_TO_CLOSE);
                    List<Event> events = new ArrayList<>(List.of(new Event.ActivityTaskStarted(next, startedAt,
                            scheduledEventId, attempt, row.workerId() == null ? "unknown" : row.workerId()), outcome));
                    List<NewTransferTask> tasks = new ArrayList<>();
                    WorkflowTaskScheduling.scheduleUnlessPending(history, state, at, next, events, tasks);
                    push(history.append(shard, new AppendRequest(workflowId, runId, next, events, tasks, List.of(), null,
                            timersOut.withTransitions(new ActivityTransition(scheduledEventId, ActivityRow.STARTED, attempt,
                                    ActivityRow.CLOSED, attempt, null, null)))));
                }
                return;
            } catch (HistoryConflictException moved) {
                // reload and decide again
            } catch (ActivityConflictException lost) {
                throw new StaleTaskException("activity " + scheduledEventId + " attempt " + attempt + " was decided by someone else first");
            }
        }
        throw new IllegalStateException("history kept moving while attempt " + attempt + " of activity " + scheduledEventId + " ended");
    }

    // ---------------------------------------------------------------- timers

    /** START_TO_CLOSE: the worker never answered. */
    public void fireStartToClose(TimerTask timer) {
        try {
            endAttempt(timer.workflowId(), timer.runId(), timer.startedEventId(), timer.attempt(), null, timer.taskId());
        } catch (StaleTaskException decidedElsewhere) {
            discard(timer);
        } catch (TimerGoneException handled) {
            // already consumed by whoever decided the attempt
        }
    }

    /** SCHEDULE_TO_START: nobody picked the activity up in time. Terminal, not retried. */
    public void fireScheduleToStart(TimerTask timer) {
        ShardContext shard = shards.shardFor(timer.workflowId());
        for (int i = 0; i < CONFLICT_RETRIES; i++) {
            Optional<ExecutionState> state = history.loadExecution(timer.shardId(), timer.workflowId(), timer.runId());
            Optional<ActivityRow> row = history.loadActivity(timer.shardId(), timer.workflowId(), timer.runId(), timer.startedEventId());
            if (state.isEmpty() || state.get().state() != ExecutionState.RUNNING || row.isEmpty()
                    || row.get().state() != ActivityRow.SCHEDULED || row.get().attempt() != timer.attempt()) {
                discard(timer);
                return;
            }
            long next = state.get().nextEventId();
            Instant at = state.get().eventTime(clock.instant()); // recorded time (ADR-030)
            List<Event> events = new ArrayList<>(List.of(
                    new Event.ActivityTaskTimedOut(next, at, timer.startedEventId(), TimeoutType.SCHEDULE_TO_START)));
            List<NewTransferTask> tasks = new ArrayList<>();
            WorkflowTaskScheduling.scheduleUnlessPending(history, state.get(), at, next, events, tasks);
            try {
                push(history.append(shard, new AppendRequest(timer.workflowId(), timer.runId(), next, events, tasks, List.of(), null,
                        StateExtras.none()
                                .withTransitions(new ActivityTransition(timer.startedEventId(), ActivityRow.SCHEDULED,
                                        timer.attempt(), ActivityRow.CLOSED, timer.attempt(), null, null))
                                .withCancelActivityTransfers(timer.startedEventId())
                                .withConsumedTimers(timer.taskId()))));
                return;
            } catch (HistoryConflictException moved) {
                // reload
            } catch (ActivityConflictException | TimerGoneException decidedElsewhere) {
                discard(timer);
                return;
            }
        }
        throw new IllegalStateException("history kept moving while timer " + timer.taskId() + " fired");
    }

    /** ACTIVITY_RETRY: the backoff is over; hand the next attempt to the outbox. */
    public void fireRetry(TimerTask timer) {
        ShardContext shard = shards.shardFor(timer.workflowId());
        Optional<ExecutionState> state = history.loadExecution(timer.shardId(), timer.workflowId(), timer.runId());
        Optional<ActivityRow> row = history.loadActivity(timer.shardId(), timer.workflowId(), timer.runId(), timer.startedEventId());
        if (state.isEmpty() || state.get().state() != ExecutionState.RUNNING || row.isEmpty()
                || row.get().state() != ActivityRow.BACKOFF || row.get().attempt() != timer.attempt()) {
            discard(timer);
            return;
        }
        Event.ActivityTaskScheduled scheduled =
                scheduledEvent(timer.shardId(), timer.workflowId(), timer.runId(), timer.startedEventId());
        Instant now = clock.instant();
        StateExtras extras = StateExtras.none()
                .withTransitions(new ActivityTransition(timer.startedEventId(), ActivityRow.BACKOFF, timer.attempt(),
                        ActivityRow.SCHEDULED, timer.attempt(), null, null))
                .withConsumedTimers(timer.taskId());
        if (scheduled.timeouts().scheduleToStart() != null) {
            extras = extras.withNewTimers(new NewTimer(TimerTask.ACTIVITY_SCHEDULE_TO_START,
                    now.plus(scheduled.timeouts().scheduleToStart()), timer.startedEventId(), timer.attempt()));
        }
        try {
            push(history.change(shard, new StateChange(timer.workflowId(), timer.runId(), null,
                    List.of(new NewTransferTask(TransferTask.ACTIVITY, timer.startedEventId(), scheduled.taskQueue())),
                    List.of(), extras)));
        } catch (ActivityConflictException | TimerGoneException decidedElsewhere) {
            discard(timer);
        }
    }

    /** The outbox row names an attempt that is no longer startable: delete it (fenced), or the transfer scan re-queues it every pass. */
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
