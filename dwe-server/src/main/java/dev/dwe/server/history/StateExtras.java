package dev.dwe.server.history;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything beyond events and outbox rows that belongs in the same fenced transaction: activity
 * rows, timers, the activity outbox rows to drop, and the workflow-task failure count.
 * {@code expectedWtFailures}/{@code newWtFailures} are both null when the count is left alone; when
 * set, the write is conditional on the old value.
 */
public record StateExtras(
        List<NewActivity> newActivities,
        List<ActivityTransition> transitions,
        List<NewTimer> newTimers,
        List<Long> consumedTimerIds,
        List<TimerSelector> cancelTimers,
        List<Long> cancelActivityTransfers,
        Integer expectedWtFailures,
        Integer newWtFailures) {

    public static StateExtras none() {
        return new StateExtras(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), null, null);
    }

    public StateExtras withNewActivities(NewActivity... a) {
        return new StateExtras(concat(newActivities, a), transitions, newTimers, consumedTimerIds, cancelTimers,
                cancelActivityTransfers, expectedWtFailures, newWtFailures);
    }

    public StateExtras withTransitions(ActivityTransition... t) {
        return new StateExtras(newActivities, concat(transitions, t), newTimers, consumedTimerIds, cancelTimers,
                cancelActivityTransfers, expectedWtFailures, newWtFailures);
    }

    public StateExtras withNewTimers(NewTimer... t) {
        return new StateExtras(newActivities, transitions, concat(newTimers, t), consumedTimerIds, cancelTimers,
                cancelActivityTransfers, expectedWtFailures, newWtFailures);
    }

    public StateExtras withConsumedTimers(Long... ids) {
        return new StateExtras(newActivities, transitions, newTimers, concat(consumedTimerIds, ids), cancelTimers,
                cancelActivityTransfers, expectedWtFailures, newWtFailures);
    }

    public StateExtras withCancelTimers(TimerSelector... s) {
        return new StateExtras(newActivities, transitions, newTimers, consumedTimerIds, concat(cancelTimers, s),
                cancelActivityTransfers, expectedWtFailures, newWtFailures);
    }

    public StateExtras withCancelActivityTransfers(Long... scheduledEventIds) {
        return new StateExtras(newActivities, transitions, newTimers, consumedTimerIds, cancelTimers,
                concat(cancelActivityTransfers, scheduledEventIds), expectedWtFailures, newWtFailures);
    }

    public StateExtras withWtFailures(int expected, int updated) {
        return new StateExtras(newActivities, transitions, newTimers, consumedTimerIds, cancelTimers,
                cancelActivityTransfers, expected, updated);
    }

    /** Appends everything {@code other} carries (its failure-count condition wins if it has one). */
    public StateExtras plus(StateExtras other) {
        return new StateExtras(concat(newActivities, other.newActivities.toArray(new NewActivity[0])),
                concat(transitions, other.transitions.toArray(new ActivityTransition[0])),
                concat(newTimers, other.newTimers.toArray(new NewTimer[0])),
                concat(consumedTimerIds, other.consumedTimerIds.toArray(new Long[0])),
                concat(cancelTimers, other.cancelTimers.toArray(new TimerSelector[0])),
                concat(cancelActivityTransfers, other.cancelActivityTransfers.toArray(new Long[0])),
                other.expectedWtFailures != null ? other.expectedWtFailures : expectedWtFailures,
                other.newWtFailures != null ? other.newWtFailures : newWtFailures);
    }

    private static <T> List<T> concat(List<T> a, T[] b) {
        List<T> all = new ArrayList<>(a);
        all.addAll(List.of(b));
        return List.copyOf(all);
    }
}
