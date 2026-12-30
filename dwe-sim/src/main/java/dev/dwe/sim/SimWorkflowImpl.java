package dev.dwe.sim;

import dev.dwe.common.RetryPolicy;
import dev.dwe.sdk.ActivityOptions;
import dev.dwe.sdk.Workflow;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Workflow code for the simulation: deterministic, driven only by its input. Each step sleeps or runs one activity;
 * an activity that exhausts its retry policy throws, which fails the workflow (invariant 6). The result is the
 * activity results joined, so the plan can predict it exactly.
 */
public class SimWorkflowImpl implements SimWorkflow {

    @Override
    public String run(SimInput input) {
        List<String> results = new ArrayList<>();
        for (int i = 0; i < input.steps().size(); i++) {
            SimInput.StepSpec step = input.steps().get(i);
            if (step.sleep()) {
                Workflow.sleep(Duration.ofSeconds(step.seconds()));
                continue;
            }
            ActivityOptions options = ActivityOptions.defaults()
                    .withTaskQueue(TASK_QUEUE)
                    .withRetryPolicy(new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), step.maxAttempts()))
                    // schedule-to-start is a day: the plan must not depend on how long a worker takes to poll
                    .withTimeouts(Duration.ofDays(1), Duration.ofSeconds(step.startToCloseSeconds()));
            results.add(Workflow.newActivityStub(SimActivities.class, options).step(i));
        }
        return String.join(",", results);
    }
}
