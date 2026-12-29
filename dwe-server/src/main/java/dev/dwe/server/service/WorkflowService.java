package dev.dwe.server.service;

import dev.dwe.common.IdempotencyKey;
import dev.dwe.common.api.GetHistoryResponse;
import dev.dwe.common.api.PollActivityTaskResponse;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.api.StartWorkflowResponse;
import dev.dwe.common.api.TaskToken;
import dev.dwe.common.event.Event;
import dev.dwe.server.history.AppendRequest;
import dev.dwe.server.history.AppendResult;
import dev.dwe.server.history.CommandApplier;
import dev.dwe.server.history.ExecutionState;
import dev.dwe.server.history.HistoryConflictException;
import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.history.NewTransferTask;
import dev.dwe.server.history.StartResult;
import dev.dwe.server.history.TransferTask;
import dev.dwe.server.matching.MatchingService;
import dev.dwe.server.shard.ShardContext;
import dev.dwe.server.shard.ShardManager;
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
 * {@link HistoryStore}; this class decides what to write, and pushes to matching only after the
 * write has committed.
 */
@Service
public class WorkflowService {

    private static final int CONFLICT_RETRIES = 5;

    private final HistoryStore history;
    private final MatchingService matching;
    private final ShardManager shards;
    private final Clock clock;
    private final Duration pollTimeout;

    public WorkflowService(
            HistoryStore history,
            MatchingService matching,
            ShardManager shards,
            Clock clock,
            @Value("${dwe.matching.poll-timeout:30s}") Duration pollTimeout) {
        this.history = history;
        this.matching = matching;
        this.shards = shards;
        this.clock = clock;
        this.pollTimeout = pollTimeout;
    }

    public StartWorkflowResponse start(StartWorkflowRequest request) {
        ShardContext shard = shards.shardFor(request.workflowId());
        StartResult result = history.start(shard, request, UUID.randomUUID(), clock.instant());
        result.tasks().forEach(matching::push);
        return new StartWorkflowResponse(result.runId(), result.started());
    }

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
            ShardContext shard = shards.shardFor(task.workflowId());
            Optional<ExecutionState> state = history.loadExecution(task.shardId(), task.workflowId(), task.runId());
            // Only the workflow task scheduled last is startable; anything else is a stale outbox row.
            if (state.isEmpty() || state.get().state() != ExecutionState.RUNNING
                    || state.get().nextEventId() != task.scheduledEventId() + 1) {
                continue;
            }
            Instant now = clock.instant();
            try {
                history.append(shard, new AppendRequest(task.workflowId(), task.runId(), state.get().nextEventId(),
                        List.of(new Event.WorkflowTaskStarted(
                                state.get().nextEventId(), now, task.scheduledEventId(), request.workerId())),
                        List.of(), List.of(task.taskId()), null));
            } catch (HistoryConflictException moved) {
                continue; // the history moved under this task: it is stale
            }
            List<Event> events = history.readHistory(task.shardId(), task.workflowId(), task.runId());
            return Optional.of(new PollWorkflowTaskResponse(
                    new TaskToken(task.shardId(), task.workflowId(), task.runId(), task.scheduledEventId(), 0),
                    state.get().workflowType(), events));
        }
    }

    public void completeWorkflowTask(RespondWorkflowTaskCompletedRequest request) {
        TaskToken token = request.taskToken();
        ShardContext shard = shards.shardFor(token.workflowId());
        ExecutionState state = history.loadExecution(token.shardId(), token.workflowId(), token.runId())
                .orElseThrow(() -> new StaleTaskException("run " + token.runId() + " does not exist"));
        List<Event> events = history.readHistory(token.shardId(), token.workflowId(), token.runId());
        Event last = events.get(events.size() - 1);
        if (!(last instanceof Event.WorkflowTaskStarted started) || started.scheduledEventId() != token.scheduledEventId()) {
            throw new StaleTaskException("workflow task " + token.scheduledEventId() + " is not the task in flight");
        }
        long next = state.nextEventId();
        Instant now = clock.instant();
        CommandApplier.Applied applied = CommandApplier.apply(request.commands(), state, next + 1, now);

        List<Event> toAppend = new ArrayList<>();
        toAppend.add(new Event.WorkflowTaskCompleted(next, now, token.scheduledEventId()));
        toAppend.addAll(applied.events());
        try {
            AppendResult result = history.append(shard, new AppendRequest(token.workflowId(), token.runId(), next,
                    toAppend, applied.newTasks(), List.of(), applied.newState()));
            result.tasks().forEach(matching::push);
        } catch (HistoryConflictException moved) {
            throw new StaleTaskException("history moved while the workflow task was being answered");
        }
    }

    public Optional<PollActivityTaskResponse> pollActivityTask(PollTaskRequest request) throws InterruptedException {
        long deadline = System.nanoTime() + pollTimeout.toNanos();
        while (true) {
            Duration remaining = Duration.ofNanos(Math.max(0, deadline - System.nanoTime()));
            Optional<TransferTask> polled = matching.poll(TransferTask.ACTIVITY, request.taskQueue(), remaining);
            if (polled.isEmpty()) {
                return Optional.empty();
            }
            TransferTask task = polled.get();
            ShardContext shard = shards.shardFor(task.workflowId());
            for (int attempt = 0; attempt < CONFLICT_RETRIES; attempt++) {
                Optional<ExecutionState> state = history.loadExecution(task.shardId(), task.workflowId(), task.runId());
                if (state.isEmpty() || state.get().state() != ExecutionState.RUNNING) {
                    break;
                }
                List<Event> events = history.readHistory(task.shardId(), task.workflowId(), task.runId());
                Event.ActivityTaskScheduled scheduled = events.stream()
                        .filter(e -> e.eventId() == task.scheduledEventId() && e instanceof Event.ActivityTaskScheduled)
                        .map(e -> (Event.ActivityTaskScheduled) e).findFirst().orElse(null);
                boolean alreadyStarted = events.stream().anyMatch(
                        e -> e instanceof Event.ActivityTaskStarted s && s.scheduledEventId() == task.scheduledEventId());
                if (scheduled == null || alreadyStarted) {
                    break;
                }
                long next = state.get().nextEventId();
                try {
                    history.append(shard, new AppendRequest(task.workflowId(), task.runId(), next,
                            List.of(new Event.ActivityTaskStarted(
                                    next, clock.instant(), task.scheduledEventId(), 1, request.workerId())),
                            List.of(), List.of(task.taskId()), null));
                } catch (HistoryConflictException moved) {
                    continue; // another write landed first: reload and try again
                }
                return Optional.of(new PollActivityTaskResponse(
                        new TaskToken(task.shardId(), task.workflowId(), task.runId(), task.scheduledEventId(), 1),
                        scheduled.activityType(), scheduled.input(),
                        IdempotencyKey.of(task.runId(), task.scheduledEventId()), 1)); // Phase 1: no retries yet, so always attempt 1
            }
        }
    }

    public void completeActivityTask(RespondActivityTaskCompletedRequest request) {
        TaskToken token = request.taskToken();
        ShardContext shard = shards.shardFor(token.workflowId());
        for (int attempt = 0; attempt < CONFLICT_RETRIES; attempt++) {
            ExecutionState state = history.loadExecution(token.shardId(), token.workflowId(), token.runId())
                    .orElseThrow(() -> new StaleTaskException("run " + token.runId() + " does not exist"));
            List<Event> events = history.readHistory(token.shardId(), token.workflowId(), token.runId());
            boolean started = events.stream().anyMatch(
                    e -> e instanceof Event.ActivityTaskStarted s && s.scheduledEventId() == token.scheduledEventId());
            boolean closed = events.stream().anyMatch(e -> e instanceof Event.ActivityTaskCompleted c
                    && c.scheduledEventId() == token.scheduledEventId());
            if (state.state() != ExecutionState.RUNNING || !started || closed) {
                throw new StaleTaskException("activity " + token.scheduledEventId() + " is not in flight");
            }
            long next = state.nextEventId();
            Instant now = clock.instant();
            try {
                AppendResult result = history.append(shard, new AppendRequest(token.workflowId(), token.runId(), next,
                        List.of(new Event.ActivityTaskCompleted(next, now, token.scheduledEventId(), request.result()),
                                new Event.WorkflowTaskScheduled(next + 1, now, state.taskQueue())),
                        List.of(new NewTransferTask(TransferTask.WORKFLOW, next + 1, state.taskQueue())),
                        List.of(), null));
                result.tasks().forEach(matching::push);
                return;
            } catch (HistoryConflictException moved) {
                // reload and look again
            }
        }
        throw new StaleTaskException("history kept moving while the activity was being completed");
    }

    public GetHistoryResponse getHistory(String workflowId, UUID runId) {
        ShardContext shard = shards.shardFor(workflowId);
        return new GetHistoryResponse(history.readHistory(shard.shardId(), workflowId, runId));
    }
}
