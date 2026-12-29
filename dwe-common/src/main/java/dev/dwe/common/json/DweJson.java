package dev.dwe.common.json;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/**
 * The one ObjectMapper for the wire contract. Instants and Durations are ISO-8601 text, absent
 * optional fields are omitted. Changing any of this changes every stored history, so the golden
 * fixtures in the tests exist to make such a change fail loudly.
 *
 * <p>Serializing a single {@code Event} or {@code Command} carries its {@code type} discriminator.
 * Serializing a bare {@code List<Event>} does not, because the element type is erased: use
 * {@code mapper().writerFor(new TypeReference<List<Event>>() {})} for collections.
 */
public final class DweJson {

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(SerializationFeature.WRITE_DURATIONS_AS_TIMESTAMPS)
            .defaultPropertyInclusion(JsonInclude.Value.construct(JsonInclude.Include.NON_NULL, JsonInclude.Include.USE_DEFAULTS))
            .build();

    private DweJson() {}

    public static ObjectMapper mapper() {
        return MAPPER;
    }
}
