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
 * is re-read and the request is sent once more; and retried with backoff until the deadline, then it is a 503.
 */
@Component
class ShardForwarder {

    static final String FORWARDED = "X-DWE-Forwarded";
    private static final Logger log = LoggerFactory.getLogger(ShardForwarder.class);

    private final ShardManager shards;
    private final OwnerDirectory directory;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final long deadlineNanos;

    ShardForwarder(ShardManager shards, OwnerDirectory directory, ObjectMapper mapper,
            @Value("${dwe.forward.deadline:5s}") Duration deadline) {
        this.shards = shards;
        this.directory = directory;
        this.mapper = mapper;
        this.deadlineNanos = deadline.toNanos();
    }

    /**
     * Empty means handle the request here. Otherwise the owner's answer, passed through.
     *
     * <p>The whole forward, every lookup, send and wait, ends within {@code deadline}. Outcomes that prove the owner did
     * not process the request (no live owner, a refused connection, a 421, a stale directory entry) are retried with
     * backoff (100 ms doubling to 1 s) until then. An outcome that leaves it unknown whether the owner committed the
     * request (a read timeout, a reset connection) is <em>not</em> retried here: the answer is 503 at once and the
     * caller's own retry is the safe one (start carries a request id; a repeated complete or fail is a stale task).
     *
     * @throws NotShardOwnerException the request was already forwarded once and this server is not the owner
     * @throws ShardUnavailableException no live, reachable owner before the deadline
     */
    Optional<ResponseEntity<byte[]>> unlessOwner(int shardId, String path, Object body, String forwardedHeader) {
        if (shards.owns(shardId)) {
            return Optional.empty();
        }
        if (forwardedHeader != null) {
            throw new NotShardOwnerException(shardId);
        }
        long deadline = System.nanoTime() + deadlineNanos;
        long backoff = Duration.ofMillis(100).toNanos();
        String why = "no live owner";
        while (true) {
            Optional<URI> owner = directory.ownerOf(shardId);
            if (owner.isEmpty()) {
                why = "no live owner";
            } else if (owner.get().toString().equals(shards.address())) {
                // the table says this server, the local flag says no: the table is stale, or the shard was just lost
                directory.invalidate(shardId);
                why = "the directory named this server";
            } else {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    break;
                }
                Attempt attempt = send(shardId, owner.get(), path, body, remaining);
                if (attempt.response != null && attempt.response.statusCode() != 421) {
                    HttpResponse<byte[]> response = attempt.response;
                    var out = ResponseEntity.status(HttpStatusCode.valueOf(response.statusCode()));
                    response.headers().firstValue("Content-Type").ifPresent(v -> out.header("Content-Type", v));
                    response.headers().firstValue("Retry-After").ifPresent(v -> out.header("Retry-After", v));
                    return Optional.of(out.body(response.body()));
                }
                directory.invalidate(shardId);
                if (attempt.response == null && !attempt.notSent) {
                    throw new ShardUnavailableException(shardId, "the owner did not answer");
                }
                why = attempt.response != null ? "the owner refused" : "owner unreachable";
            }
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                break;
            }
            sleep(shardId, Math.min(backoff, remaining));
            backoff = Math.min(backoff * 2, Duration.ofSeconds(1).toNanos());
        }
        throw new ShardUnavailableException(shardId, why + " for " + Duration.ofNanos(deadlineNanos).toMillis() + " ms");
    }

    /** Either the owner's answer, or none: {@code notSent} says the request provably never reached the owner. */
    private record Attempt(HttpResponse<byte[]> response, boolean notSent) {}

    private Attempt send(int shardId, URI owner, String path, Object body, long remainingNanos) {
        try {
            HttpRequest request = HttpRequest.newBuilder(owner.resolve(path)).timeout(Duration.ofNanos(remainingNanos))
                    .header("Content-Type", "application/json").header(FORWARDED, "1")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(body))).build();
            // HttpRequest.timeout bounds the headers, not the body: the future's own timeout bounds the whole exchange
            var future = http.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray());
            try {
                return new Attempt(future.get(remainingNanos, java.util.concurrent.TimeUnit.NANOSECONDS), false);
            } catch (java.util.concurrent.TimeoutException late) {
                future.cancel(true);
                log.warn("forwarding to {} timed out, outcome unknown shard_id={}", owner, shardId);
                return new Attempt(null, false);
            } catch (java.util.concurrent.ExecutionException failed) {
                if (failed.getCause() instanceof IOException io) {
                    throw io;
                }
                throw new IllegalStateException(failed.getCause());
            }
        } catch (java.net.ConnectException | java.net.http.HttpConnectTimeoutException e) {
            log.warn("forwarding to {} failed, not sent shard_id={}: {}", owner, shardId, e.toString());
            return new Attempt(null, true);
        } catch (IOException e) {
            log.warn("forwarding to {} failed, outcome unknown shard_id={}: {}", owner, shardId, e.toString());
            return new Attempt(null, false);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ShardUnavailableException(shardId, "interrupted");
        }
    }

    private void sleep(int shardId, long nanos) {
        try {
            Thread.sleep(Duration.ofNanos(nanos));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ShardUnavailableException(shardId, "interrupted");
        }
    }
}
