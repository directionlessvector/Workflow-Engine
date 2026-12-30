package dev.dwe.examples.scenario;

/** Which behaviour the scenario workflow should show. {@code seconds} is used by the sleeping ones. */
public record Scenario(String name, int seconds) {}
