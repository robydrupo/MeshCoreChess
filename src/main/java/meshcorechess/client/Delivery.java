package meshcorechess.client;

/**
 * The delivery of one sent message, as the player sees it (protocol §5). It only moves forward: Seen beats
 * Delivered, and both beat Not delivered, since an ACK for any attempt proves delivery (§7.1).
 */
final class Delivery {

    private MoveState state = MoveState.SENDING;

    MoveState state() {
        return state;
    }

    /** The radio reported the ACK of an attempt of this message. */
    void confirmed() {
        if (state != MoveState.SEEN) {
            state = MoveState.DELIVERED;
        }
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

    /** The opponent's client processed it: their next message includes it (§5). */
    void seen() {
        state = MoveState.SEEN;
    }
}
