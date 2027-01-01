package dev.dwe.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class DemoDownstreamTest {

    private final HttpClient http = HttpClient.newHttpClient();

    private String send(DemoDownstream d, String method, String path, String body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + d.port() + path));
        HttpRequest r = method.equals("GET") ? b.GET().build() : b.POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return http.send(r, HttpResponse.BodyHandlers.ofString()).body();
    }

    @Test
    void everyCallIsRecordedButAnEffectIsAppliedOncePerKey() throws Exception {
        try (DemoDownstream d = new DemoDownstream(0, true)) {
            send(d, "POST", "/reserve-stock", "key-1 1");
            send(d, "POST", "/reserve-stock", "key-1 2");
            send(d, "POST", "/reserve-stock", "key-2 1");
            assertEquals(3, d.calls("/reserve-stock").size());
            assertEquals(2, d.effects("/reserve-stock"));
            assertEquals("/reserve-stock key-1 1\n/reserve-stock key-1 2\n/reserve-stock key-2 1\n", send(d, "GET", "/__calls", ""));
            assertEquals("/reserve-stock key-1\n/reserve-stock key-2\n", send(d, "GET", "/__effects", ""));
        }
    }

    @Test
    void withoutDeduplicationEveryCallIsAnEffect() throws Exception {
        try (DemoDownstream d = new DemoDownstream(0, false)) {
            send(d, "POST", "/reserve-stock", "key-1 1");
            send(d, "POST", "/reserve-stock", "key-1 2");
            assertEquals(2, d.effects("/reserve-stock"));
        }
    }

    @Test
    void theFirstCallToAHeldPathWaitsForReleaseAndLaterCallsDoNot() throws Exception {
        try (DemoDownstream d = new DemoDownstream(0, true)) {
            d.hold("/reserve-stock");
            CompletableFuture<String> first = CompletableFuture.supplyAsync(() -> {
                try {
                    return send(d, "POST", "/reserve-stock", "k 1");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while (d.calls("/reserve-stock").isEmpty() && System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }
            assertEquals(1, d.calls("/reserve-stock").size(), "the held call is recorded on arrival");
            assertFalse(first.isDone(), "and is not answered yet");
            send(d, "POST", "/reserve-stock", "k 2"); // a second call is answered at once
            send(d, "POST", "/__release/reserve-stock", "");
            first.get(10, TimeUnit.SECONDS);
            assertTrue(first.isDone());
        }
    }
}
