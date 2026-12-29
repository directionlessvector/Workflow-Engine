package dev.dwe.common;

/** A failure carried across the wire: enough to report the original cause, not a live exception. */
public record Failure(String type, String message, String stackTrace) {}
