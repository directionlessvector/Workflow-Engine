package dev.dwe.common;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;

/** Payload fields are {@link JsonNode}, never {@code Object}, and never Java null. */
public final class Payloads {

    private Payloads() {}

    /**
     * Absent payloads are represented as explicit JSON null so that an event survives a round trip
     * unchanged: Jackson reads a JSON null into a {@link JsonNode} as {@link NullNode}, not as Java null.
     */
    public static JsonNode orNull(JsonNode payload) {
        return payload == null ? NullNode.getInstance() : payload;
    }
}
