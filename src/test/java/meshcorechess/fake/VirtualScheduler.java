package meshcorechess.fake;

import java.util.PriorityQueue;

import meshcorechess.time.Scheduler;

/**
 * A scheduler with a virtual clock. Nothing runs until the test asks: {@link #runUntilIdle()} runs every task that
 * is due now, {@link #advance(long)} moves the clock forward and runs what falls due on the way. Tasks due at the
 * same time run in the order they were scheduled, so every run is the same.
 */
public final class VirtualScheduler implements Scheduler {

    private record Task(long due, long seq, Runnable body, boolean[] cancelled) {
    }

    /** Guards against a test double and the client ping-ponging forever. */
    private static final int MAX_TASKS_PER_RUN = 100_000;

    private final PriorityQueue<Task> tasks = new PriorityQueue<>(
            (a, b) -> a.due != b.due ? Long.compare(a.due, b.due) : Long.compare(a.seq, b.seq));
    private long now;
    private long seq;

    public VirtualScheduler(long startMillis) {
        this.now = startMillis;
    }

    @Override
    public long nowMillis() {
        return now;
    }

    @Override
    public void post(Runnable task) {
        schedule(0, task);
    }

    @Override
    public Cancellable schedule(long delayMillis, Runnable body) {
        boolean[] cancelled = {false};
        tasks.add(new Task(now + Math.max(0, delayMillis), seq++, body, cancelled));
        return () -> cancelled[0] = true;
    }

    /** Runs every task due now, including tasks they post, without moving the clock. */
    public void runUntilIdle() {
        runUntil(now);
    }

    /** Moves the clock forward by {@code millis}, running every task that falls due on the way, in time order. */
    public void advance(long millis) {
        runUntil(now + millis);
    }

    private void runUntil(long end) {
        int ran = 0;
        while (!tasks.isEmpty() && tasks.peek().due <= end) {
            Task t = tasks.poll();
            now = Math.max(now, t.due);
            if (!t.cancelled[0]) {
                t.body.run();
            }
            if (++ran > MAX_TASKS_PER_RUN) {
                throw new IllegalStateException("too many tasks: something is looping");
            }
        }
        now = end;
    }
}
