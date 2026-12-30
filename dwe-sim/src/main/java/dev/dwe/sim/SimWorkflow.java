package dev.dwe.sim;

import dev.dwe.sdk.WorkflowMethod;

public interface SimWorkflow {

    String TYPE = "simWorkflow";
    String TASK_QUEUE = "sim";

    @WorkflowMethod(name = TYPE)
    String run(SimInput input);
}
