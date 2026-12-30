package dev.dwe.server.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dwe.server.shard.OwnerDirectory;
import dev.dwe.server.shard.ShardManager;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Sends a shard-keyed write to the server that owns the shard, one hop (ADR-024).
 *
 * <p>Whether to forward is decided from this server's <em>local</em> ownership flag, never from the directory:
 * a server that still believes it owns a shard handles the request itself and lets the database fence decide.
 * The directory only says where to send a request this server knows it cannot serve. A request that arrives
 * already forwarded is never forwarded again: a non-owner answers 421. After a 421 from the owner the directory
 * is re-read and the request is sent once more; a second refusal is a 503.
 */
@Component
class ShardForwarder {

    static final String FORWARDED = "X-DWE-Forwarded";
    private static final Logger log = LoggerFactory.getLogger(ShardForwarder.class);

    private final ShardManager shards;
    private final OwnerDirectory directory;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final Duration timeout;

    ShardForwarder(ShardManager shards, OwnerDirectory directory, ObjectMapper mapper,
            @Value("${dwe.forward.timeout:30s}") Duration timeout) {
        this.shards = shards;
        this.directory = directory;
        this.mapper = mapper;
        this.timeout = timeout;
    }

    /**
     * Empty means handle the request here. Otherwise the owner's answer, passed through.
     *
     * @throws NotShardOwnerException the request was already forwarded once and this server is not the owner
     * @throws ShardUnavailableException no live, reachable owner
     */
    Optional<ResponseEntity<byte[]>> unlessOwner(int shardId, String path, Object body, String forwardedHeader) {
        if (shards.owns(shardId)) {
            return Optional.empty();
        }
        if (forwardedHeader != null) {
            throw new NotShardOwnerException(shardId);
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            Optional<URI> owner = directory.ownerOf(shardId);
            if (owner.isEmpty()) {
                throw new ShardUnavailableException(shardId, "no live owner");
            }
            if (owner.get().toString().equals(shards.address())) {
                // the table says this server, the local flag says no: the table is stale, or the shard was just lost
                directory.invalidate(shardId);
                continue;
            }
            HttpResponse<byte[]> response = send(shardId, owner.get(), path, body);
            if (response.statusCode() == 421) {
                directory.invalidate(shardId);
                continue;
            }
            var out = ResponseEntity.status(HttpStatusCode.valueOf(response.statusCode()));
            response.headers().firstValue("Content-Type").ifPresent(v -> out.header("Content-Type", v));
            response.headers().firstValue("Retry-After").ifPresent(v -> out.header("Retry-After", v));
            return Optional.of(out.body(response.body()));
        }
        throw new ShardUnavailableException(shardId, "the owner refused twice");
    }

    private HttpResponse<byte[]> send(int shardId, URI owner, String path, Object body) {
        try {
            HttpRequest request = HttpRequest.newBuilder(owner.resolve(path)).timeout(timeout)
                    .header("Content-Type", "application/json").header(FORWARDED, "1")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(body))).build();
            return http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            directory.invalidate(shardId);
            log.warn("forwarding to {} failed shard_id={}: {}", owner, shardId, e.toString());
            throw new ShardUnavailableException(shardId, "owner unreachable");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ShardUnavailableException(shardId, "interrupted");
        }
    }
}
