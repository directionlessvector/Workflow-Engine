package dev.dwe.server.history;

/** Timers of one kind that belong to one starting event (an activity's, a workflow task's). */
public record TimerSelector(int kind, long startedEventId) {}
