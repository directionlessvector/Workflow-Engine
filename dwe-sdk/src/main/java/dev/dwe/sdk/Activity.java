package dev.dwe.sdk;

/**
 * What an activity implementation can ask about the attempt it is running in. The idempotency key
 * is the same on every attempt of one activity (invariant 4): hand it to the downstream service so a
 * retry after a crash cannot repeat the side effect. Only valid on the thread running the activity.
 */
public final class Activity {

    private record Context(String idempotencyKey, int attempt) {}

    private static final ThreadLocal<Context> CURRENT = new ThreadLocal<>();

    private Activity() {}

    public static String idempotencyKey() {
        return current().idempotencyKey();
    }

    /** 1 for the first attempt. */
    public static int attempt() {
        return current().attempt();
    }

    /** For the worker: binds the context for the duration of one activity call. */
    public static void runWith(String idempotencyKey, int attempt, Runnable body) {
        CURRENT.set(new Context(idempotencyKey, attempt));
        try {
            body.run();
        } finally {
            CURRENT.remove();
        }
    }

    private static Context current() {
        Context c = CURRENT.get();
        if (c == null) {
            throw new IllegalStateException("not inside an activity: this call is only valid in activity code");
        }
        return c;
    }
}
