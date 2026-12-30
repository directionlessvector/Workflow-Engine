package dev.dwe.server.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.server.history.HistoryStore;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** A timer is a row plus an event: it survives a restart, fires on time, and wakes the workflow. */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class SleepTest extends ServiceTest {

    private void sleepFiveSeconds() throws Exception {
        completeWorkflow(pollWorkflow(), new Command.StartTimer("t0", Duration.ofSeconds(5)));
    }

    @Test
    void startTimerRecordsTimerStartedAndWritesATimerRowDueInFiveSeconds() throws Exception {
        sleepFiveSeconds();

        var started = events(Event.TimerStarted.class);
        assertEquals(1, started.size());
        assertEquals("t0", started.get(0).timerId());
        assertEquals(1, count("SELECT count(*) FROM timer_tasks WHERE kind = 0"));
    }

    @Test
    void theTimerNeverFiresEarlyAndFiresOnceItIsDue() throws Exception {
        sleepFiveSeconds();

        advance(Duration.ofMillis(4999));
        assertEquals(0, events(Event.TimerFired.class).size(), "one millisecond early is still early");
        advance(Duration.ofMillis(1));

        var fired = events(Event.TimerFired.class);
        assertEquals(1, fired.size());
        assertEquals("t0", fired.get(0).timerId());
        assertTrue(!fired.get(0).eventTime().isBefore(events(Event.TimerStarted.class).get(0).eventTime().plusSeconds(5)),
                "TimerFired is at least five seconds after TimerStarted");
        assertEquals(0, count("SELECT count(*) FROM timer_tasks"));
    }

    @Test
    void firingWakesTheWorkflowWithANewWorkflowTask() throws Exception {
        sleepFiveSeconds();

        advance(Duration.ofSeconds(5));
        var woken = pollWorkflow();

        var last = woken.history().get(woken.history().size() - 1);
        assertTrue(last instanceof Event.WorkflowTaskStarted);
        assertTrue(woken.history().stream().anyMatch(e -> e instanceof Event.TimerFired));
    }

    @Test
    void aSleepSurvivesAServerRestartBecauseTheTimerIsReloadedFromTheTable() throws Exception {
        sleepFiveSeconds();

        timers.reset(java.util.List.of()); // everything in memory is lost
        timers.reset(new HistoryStore(dataSource).loadTimers(0)); // startup reload
        advance(Duration.ofSeconds(5));

        assertEquals(1, events(Event.TimerFired.class).size());
    }

    @Test
    void aTimerOfAClosedRunIsDiscarded() throws Exception {
        sleepFiveSeconds();
        jdbc.update("UPDATE workflow_executions SET state = 4");
        int events = history().size();

        advance(Duration.ofSeconds(5));

        assertEquals(events, history().size());
        assertEquals(0, count("SELECT count(*) FROM timer_tasks"));
    }
}
