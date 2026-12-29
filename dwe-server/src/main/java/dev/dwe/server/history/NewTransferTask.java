package dev.dwe.server.history;

/** A transfer task to create in the same transaction as the events that cause it. */
public record NewTransferTask(int kind, long scheduledEventId, String taskQueue) {}
