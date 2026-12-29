package dev.dwe.common.api;

import dev.dwe.common.event.Event;
import java.util.List;

public record GetHistoryResponse(List<Event> events) {}
