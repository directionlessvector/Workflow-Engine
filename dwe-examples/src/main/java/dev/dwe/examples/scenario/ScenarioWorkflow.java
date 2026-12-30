package dev.dwe.examples.scenario;

import dev.dwe.sdk.WorkflowMethod;

public interface ScenarioWorkflow {

    @WorkflowMethod
    String scenario(Scenario scenario);
}
