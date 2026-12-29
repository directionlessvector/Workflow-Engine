package dev.dwe.common;

import java.time.Duration;

public record ActivityTimeouts(Duration scheduleToStart, Duration startToClose) {}
