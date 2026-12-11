package meshcorechess.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** The state of a sent message (protocol §5): Sending, Delivered, Seen, Not delivered. */
class DeliveryTest {

    @Test
    void sendingThenDeliveredThenSeen() {
        Delivery d = new Delivery();
        assertEquals(MoveState.SENDING, d.state());
        d.confirmed();
        assertEquals(MoveState.DELIVERED, d.state());
        d.seen();
        assertEquals(MoveState.SEEN, d.state());
    }

    @Test
    void theOpponentsMoveCanArriveBeforeTheAck() {
        Delivery d = new Delivery();
        d.seen();
        d.confirmed(); // the ACK comes late: seen is more than delivered
        assertEquals(MoveState.SEEN, d.state());
    }

    @Test
    void noAckAfterAllAttemptsIsNotDelivered() {
        Delivery d = new Delivery();
        d.gaveUp();
        assertEquals(MoveState.NOT_DELIVERED, d.state());
    }

    @Test
    void aLateAckStillMeansDelivered() {
        Delivery d = new Delivery();
        d.gaveUp();
        d.confirmed(); // an ACK for any attempt proves delivery (§7.1)
        assertEquals(MoveState.DELIVERED, d.state());
    }

    @Test
    void aDeliveredOrSeenMessageIsNeverNotDelivered() {
        Delivery delivered = new Delivery();
        delivered.confirmed();
        delivered.gaveUp();
        assertEquals(MoveState.DELIVERED, delivered.state());
        Delivery seen = new Delivery();
        seen.seen();
        seen.gaveUp();
        assertEquals(MoveState.SEEN, seen.state());
    }

    @Test
    void theOpponentsMoveAfterGivingUpMeansSeen() {
        Delivery d = new Delivery();
        d.gaveUp();
        d.seen();
        assertEquals(MoveState.SEEN, d.state());
    }
}
