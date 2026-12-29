package dev.dwe.sdk;

import dev.dwe.sdk.internal.ActivityStubFactory;

/**
 * The workflow-visible API. Anything here that could return a different value on replay needs a
 * marker event (CLAUDE.md, invariant 1); that is why there is no clock, random or sleep yet:
 * they arrive in Phase 2 with their markers.
 */
public final class Workflow {

    private Workflow() {}

    /**
     * A proxy whose calls become activity tasks. Inside a workflow, a call returns the recorded
     * result, or records the intent to run the activity and blocks. Activity types are method
     * names, so overloaded activity methods are not allowed.
     */
    public static <T> T newActivityStub(Class<T> activityInterface, ActivityOptions options) {
        return ActivityStubFactory.create(activityInterface, options);
    }
}
