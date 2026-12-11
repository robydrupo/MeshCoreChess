package meshcorechess.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Retry on a sent message (protocol §7.2): only a message that was not delivered starts sending again. */
class DeliveryRetryTest {

    @Test
    void retryAfterNotDeliveredIsSendingAgain() {
        Delivery d = new Delivery();
        d.gaveUp();
        d.retrying();
        assertEquals(MoveState.SENDING, d.state());
        d.confirmed();
        assertEquals(MoveState.DELIVERED, d.state());
    }

    @Test
    void retryDoesNotTouchADeliveredOrSeenMessage() {
        Delivery delivered = new Delivery();
        delivered.confirmed();
        delivered.retrying();
        assertEquals(MoveState.DELIVERED, delivered.state());
        Delivery seen = new Delivery();
        seen.seen();
        seen.retrying();
        assertEquals(MoveState.SEEN, seen.state());
    }
}
