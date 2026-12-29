package dev.dwe.sdk;

import dev.dwe.common.ActivityTimeouts;
import dev.dwe.common.RetryPolicy;
import java.time.Duration;

/**
 * Where and how an activity should run. Phase 1 records the retry policy and timeouts in history
 * but does not act on them: retries and timeout timers are Phase 2. A null {@code taskQueue}
 * means the workflow's own queue.
 */
public record ActivityOptions(String taskQueue, RetryPolicy retryPolicy, ActivityTimeouts timeouts) {

    public static ActivityOptions defaults() {
        return new ActivityOptions(
                null,
                new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), 3),
                new ActivityTimeouts(Duration.ofSeconds(30), Duration.ofSeconds(60)));
    }

    public ActivityOptions withTaskQueue(String queue) {
        return new ActivityOptions(queue, retryPolicy, timeouts);
    }

    public ActivityOptions withRetryPolicy(RetryPolicy policy) {
        return new ActivityOptions(taskQueue, policy, timeouts);
    }

    public ActivityOptions withTimeouts(Duration scheduleToStart, Duration startToClose) {
        return new ActivityOptions(taskQueue, retryPolicy, new ActivityTimeouts(scheduleToStart, startToClose));
    }
}
