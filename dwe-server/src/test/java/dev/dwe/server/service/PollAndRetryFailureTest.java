package dev.dwe.server.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

import dev.dwe.common.Failure;
import dev.dwe.common.api.RespondWorkflowTaskFailedRequest;
import dev.dwe.server.history.HistoryStore;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Failures between "the task left matching" and "the task is started" must not lose the task, and a
 * lost race while re-delivering must not lose the retry. The spy wraps the real store: the database
 * still decides every outcome; the spy only injects a failure or an interleaving at one call.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class PollAndRetryFailureTest extends ServiceTest {

    @MockitoSpyBean
    HistoryStore store;

    private void failTask(dev.dwe.common.api.PollWorkflowTaskResponse task) {
        service.failWorkflowTask(new RespondWorkflowTaskFailedRequest(task.taskToken(), new Failure("E", "boom", "")));
    }

    @Test
    void aRetryThatLosesARaceKeepsItsTimerRowAndIsDeliveredOnTheNextAttempt() throws Exception {
        failTask(pollWorkflow());
        // The next write to the run finds next_event_id already moved: a real conflict from the real database.
        doAnswer(call -> {
            jdbc.update("UPDATE workflow_executions SET next_event_id = next_event_id + 1");
            return call.callRealMethod();
        }).doCallRealMethod().when(store).change(any(), any());

        advance(Duration.ofSeconds(1)); // the retry timer fires and hits the conflict

        assertEquals(1, count("SELECT count(*) FROM timer_tasks WHERE kind = 7"), "the retry timer row must survive a conflict");
        advance(Duration.ofSeconds(1)); // the processor's own retry of the failed handler
        assertEquals(2, pollWorkflow().taskToken().attempt(), "the task is redelivered");
    }

    @Test
    void aWorkflowTaskWhoseStartCannotBeWrittenGoesBackToMatching() throws Exception {
        doThrow(new IllegalStateException("database unavailable")).doCallRealMethod().when(store).append(any(), any());

        assertThrows(IllegalStateException.class, () -> service.pollWorkflowTask(POLL));

        assertEquals(1, pollWorkflow().taskToken().attempt(), "the task was not lost with the failed poll");
    }

    @Test
    void anActivityWhoseStartCannotBeWrittenGoesBackToMatching() throws Exception {
        scheduleActivity(retry(3));
        doThrow(new IllegalStateException("database unavailable")).doCallRealMethod().when(store).change(any(), any());

        assertThrows(IllegalStateException.class, () -> service.pollActivityTask(POLL));

        assertEquals(1, pollActivity().attempt(), "the activity was not lost with the failed poll");
    }

    @Test
    void aRetryDeliveryWhoseLaterStepFailsAfterCommitIsNotRequeuedOrDeliveredTwice() throws Exception {
        failTask(pollWorkflow());
        advance(Duration.ofSeconds(1)); // the retry is in matching
        // The start commits (a timeout timer is armed), then reading the history for the response fails.
        doThrow(new IllegalStateException("database unavailable")).doCallRealMethod()
                .when(store).readHistory(anyInt(), any(), any());

        assertThrows(IllegalStateException.class, () -> service.pollWorkflowTask(POLL));

        assertTrue(service.pollWorkflowTask(POLL).isEmpty(), "the committed delivery must not be handed out a second time");
        assertEquals(1, count("SELECT count(*) FROM timer_tasks WHERE kind = 4"), "and must not arm a second timeout timer");
    }

    @Test
    void aLostRaceWhileRecordingAnInvalidCommandFailureIsAStaleTaskNotAServerError() throws Exception {
        var task = pollWorkflow();
        doAnswer(call -> {
            jdbc.update("UPDATE workflow_executions SET next_event_id = next_event_id + 1");
            return call.callRealMethod();
        }).doCallRealMethod().when(store).append(any(), any());

        assertThrows(StaleTaskException.class,
                () -> completeWorkflow(task, new dev.dwe.common.command.Command.CancelTimer("t")));
    }
}
