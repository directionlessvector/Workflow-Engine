package dev.dwe.server.service;

import dev.dwe.server.history.TimerTask;
import dev.dwe.server.timer.TimerProcessor;
import org.springframework.stereotype.Component;

/** Routes a due timer to whoever owns its kind. Registered as the processor's handler. */
@Component
public class TimerService {

    private final WorkflowService workflows;
    private final ActivityService activities;

    public TimerService(WorkflowService workflows, ActivityService activities, TimerProcessor processor) {
        this.workflows = workflows;
        this.activities = activities;
        processor.setHandler(this::fire);
    }

    /** Public so the simulation can fire one timer twice (ADR-031); the processor is the only production caller. */
    public void fire(TimerTask timer) {
        switch (timer.kind()) {
            case TimerTask.USER_TIMER -> workflows.fireUserTimer(timer);
            case TimerTask.ACTIVITY_SCHEDULE_TO_START -> activities.fireScheduleToStart(timer);
            case TimerTask.ACTIVITY_START_TO_CLOSE -> activities.fireStartToClose(timer);
            case TimerTask.ACTIVITY_RETRY -> activities.fireRetry(timer);
            case TimerTask.WORKFLOW_TASK_TIMEOUT -> workflows.fireWorkflowTaskTimeout(timer);
            case TimerTask.WORKFLOW_TASK_RETRY -> workflows.fireWorkflowTaskRetry(timer);
            default -> throw new IllegalStateException("timer " + timer.taskId() + " has unknown kind " + timer.kind());
        }
    }
}
