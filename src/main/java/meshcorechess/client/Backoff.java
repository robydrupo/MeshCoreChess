package meshcorechess.client;

/** Delays between connection attempts: 1 s, doubling up to 60 s, forever (protocol §7.5, §10). */
final class Backoff {

    private static final long FIRST_MILLIS = 1_000;
    private static final long MAX_MILLIS = 60_000;

    private long next = FIRST_MILLIS;

    /** The delay before the next attempt; each call doubles the following one. */
    long next() {
        long delay = next;
        next = Math.min(next * 2, MAX_MILLIS);
        return delay;
    }

    /** Back to the first delay, after a success. */
    void reset() {
        next = FIRST_MILLIS;
    }
}
