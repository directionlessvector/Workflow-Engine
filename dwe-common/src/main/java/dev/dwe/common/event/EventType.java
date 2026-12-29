package dev.dwe.common.event;

import java.util.HashMap;
import java.util.Map;

/**
 * The stable SMALLINT stored in {@code history_events.event_type} for each event.
 *
 * <p><b>Codes are explicit and permanent.</b> Never derive one from {@link #ordinal()} and never
 * renumber, reorder-and-renumber, or reuse a retired code: committed histories contain them. To add
 * an event, add a constant with a fresh code. Codes are grouped by tens with room to grow within each
 * group; the pinning test in {@code EventTypeCodesTest} enforces all of this.
 */
public enum EventType {
    // lifecycle
    WORKFLOW_EXECUTION_STARTED(1, Event.WorkflowExecutionStarted.class),
    WORKFLOW_EXECUTION_COMPLETED(2, Event.WorkflowExecutionCompleted.class),
    WORKFLOW_EXECUTION_FAILED(3, Event.WorkflowExecutionFailed.class),
    WORKFLOW_EXECUTION_TIMED_OUT(4, Event.WorkflowExecutionTimedOut.class),
    WORKFLOW_EXECUTION_TERMINATED(5, Event.WorkflowExecutionTerminated.class),
    WORKFLOW_EXECUTION_CONTINUED_AS_NEW(6, Event.WorkflowExecutionContinuedAsNew.class),

    // workflow task
    WORKFLOW_TASK_SCHEDULED(10, Event.WorkflowTaskScheduled.class),
    WORKFLOW_TASK_STARTED(11, Event.WorkflowTaskStarted.class),
    WORKFLOW_TASK_COMPLETED(12, Event.WorkflowTaskCompleted.class),
    WORKFLOW_TASK_FAILED(13, Event.WorkflowTaskFailed.class),
    WORKFLOW_TASK_TIMED_OUT(14, Event.WorkflowTaskTimedOut.class),

    // activity
    ACTIVITY_TASK_SCHEDULED(20, Event.ActivityTaskScheduled.class),
    ACTIVITY_TASK_STARTED(21, Event.ActivityTaskStarted.class),
    ACTIVITY_TASK_COMPLETED(22, Event.ActivityTaskCompleted.class),
    ACTIVITY_TASK_FAILED(23, Event.ActivityTaskFailed.class),
    ACTIVITY_TASK_TIMED_OUT(24, Event.ActivityTaskTimedOut.class),
    ACTIVITY_TASK_CANCEL_REQUESTED(25, Event.ActivityTaskCancelRequested.class),
    ACTIVITY_TASK_CANCELED(26, Event.ActivityTaskCanceled.class),

    // timer
    TIMER_STARTED(30, Event.TimerStarted.class),
    TIMER_FIRED(31, Event.TimerFired.class),
    TIMER_CANCELED(32, Event.TimerCanceled.class),

    // external
    WORKFLOW_EXECUTION_SIGNALED(40, Event.WorkflowExecutionSignaled.class),
    WORKFLOW_EXECUTION_CANCEL_REQUESTED(41, Event.WorkflowExecutionCancelRequested.class),

    // marker
    MARKER_RECORDED(50, Event.MarkerRecorded.class);

    private static final Map<Class<? extends Event>, EventType> BY_CLASS = new HashMap<>();
    private static final Map<Short, EventType> BY_CODE = new HashMap<>();

    static {
        for (EventType type : values()) {
            if (BY_CLASS.put(type.eventClass, type) != null) {
                throw new IllegalStateException("event class mapped twice: " + type.eventClass);
            }
            if (BY_CODE.put(type.code, type) != null) {
                throw new IllegalStateException("duplicate event type code: " + type.code);
            }
        }
    }

    private final short code;
    private final Class<? extends Event> eventClass;

    EventType(int code, Class<? extends Event> eventClass) {
        if (code < 1 || code > Short.MAX_VALUE) {
            throw new IllegalArgumentException("event type code must be 1..32767: " + code);
        }
        this.code = (short) code;
        this.eventClass = eventClass;
    }

    public short code() {
        return code;
    }

    public Class<? extends Event> eventClass() {
        return eventClass;
    }

    public static EventType of(Class<? extends Event> eventClass) {
        EventType type = BY_CLASS.get(eventClass);
        if (type == null) {
            throw new IllegalArgumentException("no event type for " + eventClass);
        }
        return type;
    }

    public static EventType fromCode(short code) {
        EventType type = BY_CODE.get(code);
        if (type == null) {
            throw new IllegalArgumentException("unknown event type code: " + code);
        }
        return type;
    }
}
