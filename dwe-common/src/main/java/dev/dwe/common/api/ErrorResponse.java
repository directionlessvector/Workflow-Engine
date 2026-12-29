package dev.dwe.common.api;

/** Body of every non-2xx answer. {@code code} is stable and machine-readable; {@code message} is for people. */
public record ErrorResponse(String code, String message) {}
