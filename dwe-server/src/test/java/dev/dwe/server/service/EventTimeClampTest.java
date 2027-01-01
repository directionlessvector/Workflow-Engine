package dev.dwe.server.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.Failure;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondActivityTaskFailedRequest;
import dev.dwe.common.api.RespondWorkflowTaskFailedRequest;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.server.history.HistoryStore;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * ADR-030: the time recorded on an event is max(clock, last_event_time of the row the append is conditional on). One test
 * per write path that appends (the clock of the server that writes is behind the run's last event), and one that the
 * timers created beside the events stay on the raw clock. The clock is moved backwards by hand: what a run sees when its
 * shard moves to a server whose clock is behind, or when one server's clock steps back.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class EventTimeClampTest extends ServiceTest {

    private static final Duration BACK = Duration.ofSeconds(-5);

    /** Every event is at or after the one before it, and the row's last_event_time is the last event's time. */
    private void assertMonotone() {
        List<Event> events = history();
        for (int i = 1; i < events.size(); i++) {
            assertFalse(events.get(i).eventTime().isBefore(events.get(i - 1).eventTime()),
                    "event " + events.get(i).eventId() + " (" + events.get(i).getClass().getSimpleName() + ") at " + events.get(i).eventTime()
                            + " is before event " + events.get(i - 1).eventId() + " at " + events.get(i - 1).eventTime());
        }
        Instant last = jdbc.queryForObject("SELECT last_event_time FROM workflow_executions", Timestamp.class).toInstant();
        assertEquals(events.get(events.size() - 1).eventTime(), last, "last_event_time is the time of the last event");
    }

    private Instant timerDueAt(String kindSql) {
        return jdbc.queryForObject("SELECT fire_at FROM timer_tasks WHERE " + kindSql, Timestamp.class).toInstant();
    }

    // ------------------------------------------------------------------ start

    @Test
    void startGivesTheFirstTwoEventsOneInstantAndTheRowTheSameLastEventTime() {
        var events = history();
        assertEquals(2, events.size());
        assertEquals(events.get(0).eventTime(), events.get(1).eventTime());
        assertMonotone();
    }

    // ------------------------------------------------------------------ WorkflowService.startWorkflowTask

    @Test
    void startingAWorkflowTaskOnAServerThatIsBehindDoesNotGoBackInTime() throws Exception {
        clock.advance(BACK);
        pollWorkflow();
        assertMonotone();
    }

    // ------------------------------------------------------------------ WorkflowService.completeWorkflowTask

    @Test
    void completingAWorkflowTaskOnAServerThatIsBehindDoesNotGoBackInTimeAndTimersStayOnTheRawClock() throws Exception {
        var task = pollWorkflow();
        Instant raw = clock.instant().plus(BACK);
        clock.advance(BACK);
        completeWorkflow(task, new Command.StartTimer("t0", Duration.ofSeconds(5)), schedule("charge", retry(1), timeouts()));

        assertMonotone();
        assertEquals(raw.plusSeconds(5), timerDueAt("kind = 0"), "the user timer is due at the raw clock plus its delay, not the clamped time");
        assertEquals(raw.plusSeconds(10), timerDueAt("kind = 1"), "the schedule-to-start deadline is on the raw clock");
    }

    // ------------------------------------------------------------------ WorkflowService.recordFailure

    @Test
    void recordingAWorkflowTaskFailureOnAServerThatIsBehindDoesNotGoBackInTime() throws Exception {
        var task = pollWorkflow();
        clock.advance(BACK);
        service.failWorkflowTask(new RespondWorkflowTaskFailedRequest(task.taskToken(), new Failure("Boom", "x", "")));
        assertMonotone();
        assertTrue(events(Event.WorkflowTaskFailed.class).size() == 1);
    }

    // ------------------------------------------------------------------ WorkflowService.fireUserTimer

    @Test
    void aUserTimerFiredOnAServerThatIsBehindDoesNotGoBackInTime() throws Exception {
        completeWorkflow(pollWorkflow(), new Command.StartTimer("t0", Duration.ofSeconds(5)), schedule("charge", retry(1), timeouts()));
        clock.advance(Duration.ofSeconds(8)); // not run yet: the timer is due, the activity's deadline (10 s) is not
        var activity = pollActivity();
        service.completeActivityTask(new RespondActivityTaskCompletedRequest(activity.taskToken(), TextNode.valueOf("ok")));
        // events so far are at +8 s; the server now fires the timer with a clock that is 2 s behind that, but past the due time
        clock.advance(Duration.ofSeconds(-2));
        timers.runDue();
        assertEquals(1, events(Event.TimerFired.class).size());
        assertMonotone();
    }

    // ------------------------------------------------------------------ ActivityService.complete

    @Test
    void completingAnActivityOnAServerThatIsBehindDoesNotGoBackInTime() throws Exception {
        scheduleActivity(retry(1));
        clock.advance(BACK);
        var activity = pollActivity(); // started_at is the slow clock's
        service.completeActivityTask(new RespondActivityTaskCompletedRequest(activity.taskToken(), TextNode.valueOf("ok")));
        assertMonotone();
        assertEquals(1, events(Event.ActivityTaskCompleted.class).size());
    }

    @Test
    void anActivityStartedOnAFastServerAndCompletedOnASlowOneKeepsItsStartedAndCompletedEventsInOrder() throws Exception {
        scheduleActivity(retry(1));
        clock.advance(Duration.ofSeconds(5));
        var activity = pollActivity(); // started_at is the fast clock's: +5 s
        clock.advance(Duration.ofSeconds(-10)); // the shard moved to a server 10 s behind
        service.completeActivityTask(new RespondActivityTaskCompletedRequest(activity.taskToken(), TextNode.valueOf("ok")));
        assertMonotone();
    }

    @Test
    void anActivityStartedOnAFastServerAndFailedForGoodOnASlowOneKeepsItsEventsInOrder() throws Exception {
        scheduleActivity(retry(1));
        clock.advance(Duration.ofSeconds(5));
        var activity = pollActivity();
        clock.advance(Duration.ofSeconds(-10));
        service.failActivityTask(new RespondActivityTaskFailedRequest(activity.taskToken(), new Failure("Declined", "no", "")));
        assertMonotone();
    }

    // ------------------------------------------------------------------ ActivityService.endAttempt (final failure)

    @Test
    void theFinalFailureOfAnActivityOnAServerThatIsBehindDoesNotGoBackInTime() throws Exception {
        scheduleActivity(retry(1));
        clock.advance(BACK);
        var activity = pollActivity();
        service.failActivityTask(new RespondActivityTaskFailedRequest(activity.taskToken(), new Failure("Declined", "no", "")));
        assertMonotone();
        assertEquals(1, events(Event.ActivityTaskFailed.class).size());
    }

    // ------------------------------------------------------------------ ActivityService.fireScheduleToStart

    @Test
    void aScheduleToStartTimeoutFiredOnAServerThatIsBehindDoesNotGoBackInTime() throws Exception {
        var task = pollWorkflow();
        completeWorkflow(task, new Command.StartTimer("t0", Duration.ofSeconds(5)),
                schedule("charge", retry(1), new dev.dwe.common.ActivityTimeouts(Duration.ofSeconds(30), Duration.ofSeconds(5))));
        advance(Duration.ofSeconds(5)); // the timer fires: a workflow task is scheduled
        clock.advance(Duration.ofSeconds(35)); // not run: now +40 s
        pollWorkflow(); // WorkflowTaskStarted at +40 s
        clock.advance(Duration.ofSeconds(-8)); // +32 s: past the 30 s deadline, behind the last event
        timers.runDue();
        assertEquals(1, events(Event.ActivityTaskTimedOut.class).size(), "the schedule-to-start timeout fired");
        assertMonotone();
    }

    // ------------------------------------------------------------------ the row carries the time

    @Test
    void loadExecutionReturnsTheRowsLastEventTime() {
        var loaded = new HistoryStore(dataSource).loadExecution(0, "order-1", runId).orElseThrow();
        assertEquals(history().get(history().size() - 1).eventTime(), loaded.lastEventTime());
    }
}
