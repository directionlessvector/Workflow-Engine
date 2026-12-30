package dev.dwe.server.config;

import java.util.UUID;

/**
 * Where the server gets the ids it makes up itself: run ids and its own owner id. Production uses
 * random UUIDs; the simulation (ADR-028) supplies a seeded sequence so a seed reproduces ids.
 */
@FunctionalInterface
public interface IdSource {

    UUID next();

    static IdSource random() {
        return UUID::randomUUID;
    }
}
