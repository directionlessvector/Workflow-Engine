package dev.dwe.server.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.Failure;
import dev.dwe.common.IdempotencyKey;
import dev.dwe.common.TimeoutType;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondActivityTaskFailedRequest;
import dev.dwe.common.event.Event;
import dev.dwe.server.history.ActivityRow;
import dev.dwe.server.history.ExecutionState;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * How a crash during an activity is recovered (ADR-018): the server, not the worker, owns retries.
 * A dead worker is noticed by the start-to-close timer; every attempt carries the same key.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ActivityRecoveryTest extends ServiceTest {

    @Test
    void aWorkerThatDiesAfterTakingTheTaskIsRecoveredByTheStartToCloseTimerWithTheSameKey() throws Exception {
        long scheduled = scheduleActivity(retry(3));
        var first = pollActivity();
        assertEquals(1, first.attempt());
        int eventsBefore = history().size();

        advance(Duration.ofSeconds(5)); // start-to-close fires: the worker never answered

        assertEquals(ActivityRow.BACKOFF, activityState());
        assertEquals(2, activityAttempt());
        assertEquals(eventsBefore, history().size(), "a retried attempt writes no history event");
        advance(Duration.ofSeconds(1)); // the first backoff is the initial interval
        var second = pollActivity();
        assertEquals(2, second.attempt());
        assertEquals(first.idempotencyKey(), second.idempotencyKey());
        assertEquals(IdempotencyKey.of(runId, scheduled), second.idempotencyKey());
    }

    @Test
    void aLateReportFromAnEarlierAttemptIsRefusedAndTheLiveAttemptStillCompletes() throws Exception {
        scheduleActivity(retry(3));
        var first = pollActivity();
        advance(Duration.ofSeconds(5));
        advance(Duration.ofSeconds(1));
        var second = pollActivity();

        assertThrows(StaleTaskException.class, () -> service.completeActivityTask(
                new RespondActivityTaskCompletedRequest(first.taskToken(), TextNode.valueOf("late"))));
        service.completeActivityTask(new RespondActivityTaskCompletedRequest(second.taskToken(), TextNode.valueOf("ok")));

        var started = events(Event.ActivityTaskStarted.class);
        assertEquals(1, started.size());
        assertEquals(2, started.get(0).attempt());
        assertEquals(TextNode.valueOf("ok"), events(Event.ActivityTaskCompleted.class).get(0).result());
        assertEquals(ActivityRow.CLOSED, activityState());
    }

    @Test
    void aWorkerReportedFailureRetriesThenExhaustionFailsWithTheOriginalCause() throws Exception {
        scheduleActivity(retry(2));
        var first = pollActivity();
        service.failActivityTask(new RespondActivityTaskFailedRequest(first.taskToken(), new Failure("CardDeclined", "try 1", "")));
        assertEquals(0, events(Event.ActivityTaskFailed.class).size(), "attempt 1 was retried, not recorded");
        advance(Duration.ofSeconds(1));
        var second = pollActivity();

        service.failActivityTask(new RespondActivityTaskFailedRequest(second.taskToken(), new Failure("CardDeclined", "try 2", "")));

        var failed = events(Event.ActivityTaskFailed.class);
        assertEquals(1, failed.size());
        assertEquals("CardDeclined", failed.get(0).failure().type());
        assertEquals("try 2", failed.get(0).failure().message(), "the last attempt's cause is the one carried");
        assertEquals(2, events(Event.ActivityTaskStarted.class).get(0).attempt());
        assertTrue(history().get(history().size() - 1) instanceof Event.WorkflowTaskScheduled, "the workflow is woken");
        assertEquals(ActivityRow.CLOSED, activityState());
        assertEquals(ExecutionState.RUNNING, count("SELECT state FROM workflow_executions"), "the activity failing is the workflow's business");
    }

    @Test
    void theDelayBetweenAttemptsGrowsExponentially() throws Exception {
        scheduleActivity(retry(5));
        var delays = new java.util.ArrayList<Long>();
        for (int attempt = 1; attempt <= 3; attempt++) {
            var task = pollActivity();
            service.failActivityTask(new RespondActivityTaskFailedRequest(task.taskToken(), new Failure("E", "x", "")));
            java.time.Instant fireAt = jdbc.queryForObject(
                    "SELECT fire_at FROM timer_tasks WHERE kind = 3", java.sql.Timestamp.class).toInstant();
            delays.add(Duration.between(clock.instant(), fireAt).toSeconds());
            advance(Duration.ofSeconds(delays.get(delays.size() - 1)));
        }

        assertEquals(java.util.List.of(1L, 2L, 4L), delays);
    }

    @Test
    void anActivityNobodyPicksUpTimesOutOnScheduleToStartAndIsNotRetried() throws Exception {
        scheduleActivity(retry(5));

        advance(Duration.ofSeconds(10));

        var timedOut = events(Event.ActivityTaskTimedOut.class);
        assertEquals(1, timedOut.size());
        assertEquals(TimeoutType.SCHEDULE_TO_START, timedOut.get(0).timeoutType());
        assertEquals(0, events(Event.ActivityTaskStarted.class).size(), "it never started");
        assertEquals(ActivityRow.CLOSED, activityState());
        assertEquals(0, count("SELECT count(*) FROM transfer_tasks WHERE kind = 1"), "the outbox row is not left to be handed out");
        assertTrue(service.pollActivityTask(POLL).isEmpty(), "nothing is left to poll");
    }

    @Test
    void whenStartToCloseTimeoutsExhaustTheAttemptsTheOutcomeIsATimedOutEvent() throws Exception {
        scheduleActivity(retry(1));
        pollActivity();

        advance(Duration.ofSeconds(5));

        var timedOut = events(Event.ActivityTaskTimedOut.class);
        assertEquals(1, timedOut.size());
        assertEquals(TimeoutType.START_TO_CLOSE, timedOut.get(0).timeoutType());
        assertEquals(1, events(Event.ActivityTaskStarted.class).get(0).attempt());
    }

    @Test
    void zeroMaximumAttemptsKeepsRetryingForever() throws Exception {
        scheduleActivity(retry(0));

        for (int i = 0; i < 6; i++) {
            var task = pollActivity();
            service.failActivityTask(new RespondActivityTaskFailedRequest(task.taskToken(), new Failure("E", "x", "")));
            advance(Duration.ofSeconds(30)); // past any backoff
        }

        assertEquals(0, events(Event.ActivityTaskFailed.class).size());
        assertEquals(7, activityAttempt());
    }

    @Test
    void aCompletionBeforeTheTimerMeansTheTimerDoesNothingWhenItFires() throws Exception {
        scheduleActivity(retry(3));
        var task = pollActivity();
        service.completeActivityTask(new RespondActivityTaskCompletedRequest(task.taskToken(), TextNode.valueOf("ok")));
        int events = history().size();

        advance(Duration.ofMinutes(5));

        assertEquals(events, history().size());
        assertEquals(ActivityRow.CLOSED, activityState());
        assertEquals(0, count("SELECT count(*) FROM timer_tasks"), "completion removed the activity's timers");
    }

    @Test
    void timersSurviveAServerRestartBecauseTheyAreReloadedFromTheTable() throws Exception {
        scheduleActivity(retry(3));
        pollActivity();

        timers.reset(java.util.List.of()); // the process lost everything it held in memory
        advance(Duration.ofSeconds(5));
        assertEquals(ActivityRow.STARTED, activityState(), "nothing fires from an empty heap");

        timers.reset(new dev.dwe.server.history.HistoryStore(dataSource).loadTimers(0)); // startup reload
        advance(Duration.ofSeconds(0));

        assertEquals(ActivityRow.BACKOFF, activityState());
    }

    @Test
    void aTimerForARunThatAlreadyClosedIsDiscardedAndWritesNothing() throws Exception {
        scheduleActivity(retry(3));
        pollActivity();
        jdbc.update("UPDATE workflow_executions SET state = 1");
        int events = history().size();

        advance(Duration.ofSeconds(5));

        assertEquals(events, history().size());
        assertEquals(0, count("SELECT count(*) FROM timer_tasks WHERE kind = 2"));
    }
}
