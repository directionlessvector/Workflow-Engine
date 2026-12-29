package dev.dwe.common.api;

/** Used for both workflow-task and activity-task polls; the endpoint says which. */
public record PollTaskRequest(String taskQueue, String workerId) {}
