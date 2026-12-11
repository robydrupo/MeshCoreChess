package meshcorechess.client;

/**
 * The delivery of one sent message, as the player sees it (protocol §5). It only moves forward: Seen beats
 * Delivered, and both beat Not delivered, since an ACK for any attempt proves delivery (§7.1).
 */
final class Delivery {

    private MoveState state = MoveState.SENDING;
    /** The attempt being sent now (protocol §7.1), kept so a restart resumes from it (§7.3). */
    int attempt;
    private final java.util.List<Runnable> whenDone = new java.util.ArrayList<>();

    /** Runs {@code r} once the message is delivered or seen (now, if it already is). */
    void whenDone(Runnable r) {
        if (done()) {
            r.run();
        } else {
            whenDone.add(r);
        }
    }

    boolean isDone() {
        return done();
    }

    private boolean done() {
        return state == MoveState.DELIVERED || state == MoveState.SEEN;
    }

    private void fire() {
        if (done()) {
            java.util.List<Runnable> rs = java.util.List.copyOf(whenDone);
            whenDone.clear();
            rs.forEach(Runnable::run);
        }
    }

    MoveState state() {
        return state;
    }

    /** The radio reported the ACK of an attempt of this message. */
    void confirmed() {
        if (state != MoveState.SEEN) {
            state = MoveState.DELIVERED;
        }
        fire();
    }

    /** All attempts ran out without an ACK (§7.1); the retry timer comes with MES-9. */
    void gaveUp() {
        if (state == MoveState.SENDING) {
            state = MoveState.NOT_DELIVERED;
        }
    }

    /** The player pressed Retry on a message that was not delivered: a new sequence of attempts (§7.2). */
    void retrying() {
        if (state == MoveState.NOT_DELIVERED) {
            state = MoveState.SENDING;
        }
    }

    /** The state saved before a restart (§7.3). */
    void restore(MoveState saved) {
        state = saved;
        fire();
    }

    /** The opponent's client processed it: their next message includes it (§5). */
    void seen() {
        state = MoveState.SEEN;
        fire();
    }
}
