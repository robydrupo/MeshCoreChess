package meshcorechess.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;

/** MES-4 integration: the radio is busy twice, then accepts. */
class BusyRadioTest {

    private static final long T0 = 1_767_225_600_000L;

    @Test
    void theClientRetriesAfterOneThenTwoSecondsThenConnectsWithNothingOnAir() {
        VirtualScheduler scheduler = new VirtualScheduler(T0);
        SimulatedMesh mesh = new SimulatedMesh();
        FakeRadio radio = new FakeRadio("Player", scheduler, mesh);
        radio.addContact("Rocca");
        radio.busyFor(2);

        Client client = new Client(radio.link(), scheduler);
        client.connect();
        scheduler.advance(10_000);

        assertEquals(List.of(T0, T0 + 1_000, T0 + 3_000), radio.connectionAttemptTimes());
        assertTrue(client.canStartGame(), "connected after the third attempt");
        assertEquals("Connected", client.status());
        assertEquals(List.of(), mesh.airLog());
    }
}
