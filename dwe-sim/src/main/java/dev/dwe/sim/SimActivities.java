package dev.dwe.sim;

/** The activity interface the sim workflow calls. The activity type on the wire is the method name, {@code step}. */
public interface SimActivities {
    String step(int index);
}
