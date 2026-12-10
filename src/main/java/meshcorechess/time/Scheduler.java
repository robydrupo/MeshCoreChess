package meshcorechess.time;

/**
 * Time and task execution for the client. All client work runs as tasks on one scheduler, one at a time, so the
 * client never needs locks. In tests a virtual scheduler runs the tasks and moves time forward on demand.
 */
public interface Scheduler {

    /** Current time in milliseconds. */
    long nowMillis();

    /** Runs the task as soon as possible, after the tasks already waiting. */
    void post(Runnable task);

    /** Runs the task after the given delay; the returned handle cancels it. */
    Cancellable schedule(long delayMillis, Runnable task);

    interface Cancellable {
        void cancel();
    }
}
