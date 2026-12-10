package meshcorechess.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HexFormat;
import java.util.List;

import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;

/** MES-2 integration: what the client sends to a (fake) radio when it connects. */
class ConnectionTest {

    private final VirtualScheduler scheduler = new VirtualScheduler(1_767_225_600_000L);
    private final SimulatedMesh mesh = new SimulatedMesh();
    private final FakeRadio radio = new FakeRadio("Player", scheduler, mesh);

    @Test
    void connectingSendsTheStartCommandsInOrderAndNothingOnAir() {
        radio.addContact("Rocca");

        Client client = new Client(radio.link(), scheduler);
        client.connect();
        scheduler.runUntilIdle();

        // DEVICE_QUERY first: it tells the radio which protocol version the app speaks (MyMesh.cpp:1045-1046),
        // which decides the format of incoming messages (V3 from version 3, MyMesh.cpp:430-437).
        List<String> sent = radio.framesFromApp().stream().map(HexFormat.of()::formatHex).toList();
        assertEquals(List.of(
                "1603",                                         // DEVICE_QUERY, app protocol version 3
                "0100000000000000" + hex("MeshCoreChess"),      // APP_START: 7 reserved bytes, app name
                "04",                                           // GET_CONTACTS
                "05",                                           // GET_DEVICE_TIME
                "0a"),                                          // SYNC_NEXT_MESSAGE: read what queued meanwhile (§7.5)
                sent);
        assertEquals(List.of(), mesh.airLog());
    }

    private static String hex(String ascii) {
        return HexFormat.of().formatHex(ascii.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }
}
