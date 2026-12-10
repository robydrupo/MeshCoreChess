package meshcorechess.client;

/** The delivery of one sent message, as the player sees it (protocol §5). */
final class Delivery {

    private MoveState state = MoveState.SENDING;

    MoveState state() {
        return state;
    }

    /** The radio reported the ACK of an attempt of this message. */
    void confirmed() {
        state = MoveState.DELIVERED;
    }

    /** The opponent's client processed it: their next message includes it (§5). */
    void seen() {
        state = MoveState.SEEN;
    }
}
