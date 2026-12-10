package meshcorechess.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Reconnect delays: 1 s doubling to 60 s, forever (protocol §7.5, §10). */
class BackoffTest {

    @Test
    void delaysDoubleUpToOneMinuteAndStayThere() {
        Backoff b = new Backoff();
        List<Long> delays = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            delays.add(b.next());
        }
        assertEquals(List.of(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L, 60_000L, 60_000L, 60_000L),
                delays);
    }

    @Test
    void neverStopsAndNeverOverflows() {
        Backoff b = new Backoff();
        for (int i = 0; i < 1_000; i++) {
            b.next();
        }
        assertEquals(60_000L, b.next());
    }

    @Test
    void startsAgainFromOneSecondAfterASuccess() {
        Backoff b = new Backoff();
        b.next();
        b.next();
        b.reset();
        assertEquals(1_000L, b.next());
    }
}
