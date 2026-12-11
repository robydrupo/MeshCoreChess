package meshcorechess.fake;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Direct messages between two fake radios that are neighbours, as the firmware handles them (MeshCore 0ec90837):
 * send ({@code MyMesh.cpp:1121-1165}), receive and queue ({@code BaseChatMesh.cpp:238-267}, {@code MyMesh.cpp:225-247,
 * 427-460}), fetch ({@code MyMesh.cpp:1406-1414}) and the delivery push ({@code MyMesh.cpp:404-425}).
 */
class SimulatedMeshTest {

    private static final long TS = 1_767_225_700L;

    private VirtualScheduler scheduler;
    private SimulatedMesh mesh;
    private FakeRadio rocca;
    private FakeRadio colle;
    private RawApp roccaApp;
    private RawApp colleApp;

    @BeforeEach
    void twoNeighbours() {
        scheduler = new VirtualScheduler(1_767_225_600_000L);
        mesh = new SimulatedMesh();
        rocca = new FakeRadio("Rocca", scheduler, mesh);
        colle = new FakeRadio("Colle", scheduler, mesh);
        rocca.addNeighbour("Colle");
        colle.addNeighbour("Rocca");
        roccaApp = new RawApp(rocca);
        colleApp = new RawApp(colle);
        scheduler.runUntilIdle();
    }

    @Test
    void aDirectMessageIsAckedQueuedAndFetched() throws Exception {
        roccaApp.sendText("Colle", 0, TS, "hello");
        scheduler.advance(1_000); // airtime and ACK delay take virtual time

        String ack = hex(expectedAck(TS, 0, "hello", "Rocca"));
        // est_timeout = 500 + (6 × airtime + 250) × 1, fictional airtime 100 ms (MyMesh.cpp:877-883)
        assertEquals("0600" + ack + hex32(1350), roccaApp.frames().get(0), "SENT, direct");
        assertTrue(roccaApp.frames().get(1).startsWith("82" + ack), "SEND_CONFIRMED with the same ACK");
        assertEquals(List.of("83"), colleApp.frames(), "MSG_WAITING");

        colleApp.syncNext();
        colleApp.syncNext();
        scheduler.advance(1_000); // airtime and ACK delay take virtual time
        String text = HexFormat.of().formatHex("hello".getBytes(StandardCharsets.US_ASCII));
        assertEquals("10" + "28" + "0000" + hex(prefix("Rocca")) + "ff" + "00" + hex32(TS) + text,
                colleApp.frames().get(1), "CONTACT_MSG_RECV_V3, snr 10, direct");
        assertEquals("0a", colleApp.frames().get(2), "NO_MORE_MESSAGES");

        assertEquals(List.of("Rocca DM direct 22", "Colle ACK direct 8"), log());
    }

    @Test
    void anUnknownRecipientIsAnErrorAndNothingIsSent() {
        roccaApp.sendText("Giulia", 0, TS, "hello");
        scheduler.advance(1_000); // airtime and ACK delay take virtual time
        assertEquals(List.of("0102"), roccaApp.frames(), "ERR_CODE_NOT_FOUND");
        assertEquals(List.of(), log());
    }

    @Test
    void aReceiverWithoutTheSenderAsContactCannotDecryptIt() {
        FakeRadio giulia = new FakeRadio("Giulia", scheduler, mesh);
        rocca.addNeighbour("Giulia");
        RawApp giuliaApp = new RawApp(giulia);
        roccaApp.sendText("Giulia", 0, TS, "hello");
        scheduler.advance(1_000); // airtime and ACK delay take virtual time
        assertEquals(List.of(), giuliaApp.frames(), "nothing queued");
        assertEquals(1, roccaApp.frames().size(), "SENT only, no SEND_CONFIRMED");
        assertEquals(List.of("Rocca DM direct 22"), log());
    }

    @Test
    void aLostAckLeavesTheMessageDeliveredButUnconfirmed() {
        mesh.dropNext("Colle", "ACK");
        roccaApp.sendText("Colle", 0, TS, "hello");
        scheduler.advance(1_000); // airtime and ACK delay take virtual time
        assertEquals(1, roccaApp.frames().size(), "SENT only");
        assertEquals(List.of("83"), colleApp.frames());
        assertEquals(List.of("Rocca DM direct 22", "Colle ACK direct 8"), log(), "the ACK was on air");
    }

    @Test
    void aLostMessageIsNeitherQueuedNorAcked() {
        mesh.dropNext("Rocca", "DM");
        roccaApp.sendText("Colle", 0, TS, "hello");
        scheduler.advance(1_000); // airtime and ACK delay take virtual time
        assertEquals(List.of(), colleApp.frames());
        assertEquals(List.of("Rocca DM direct 22"), log());
    }

    @Test
    void theSamePacketTwiceIsDroppedButANewAttemptIsDeliveredAgain() {
        roccaApp.sendText("Colle", 0, TS, "hello");
        roccaApp.sendText("Colle", 0, TS, "hello"); // same packet hash (Mesh.cpp:94-142)
        roccaApp.sendText("Colle", 1, TS + 1, "hello"); // a retry: new packet
        scheduler.advance(1_000); // airtime and ACK delay take virtual time
        assertEquals(List.of("83", "83"), colleApp.frames(), "queued twice, not three times");
    }

    @Test
    void aFullQueueDropsTheNewMessageButStillAcksIt() {
        for (int i = 0; i < 17; i++) {
            roccaApp.sendText("Colle", 0, TS + i, "m" + i);
        }
        scheduler.advance(1_000); // airtime and ACK delay take virtual time
        colleApp.clear();
        for (int i = 0; i < 18; i++) {
            colleApp.syncNext();
        }
        scheduler.advance(1_000); // airtime and ACK delay take virtual time
        List<String> frames = colleApp.frames();
        assertEquals(16, frames.stream().filter(f -> f.startsWith("10")).count(), "16 queued (MyMesh.h:62)");
        assertEquals("0a", frames.get(16));
        assertEquals(17, log().stream().filter(l -> l.startsWith("Colle ACK")).count(), "all 17 ACKed");
    }

    private List<String> log() {
        return mesh.airLog().stream().map(p -> p.from() + " " + p.kind() + " " + p.route() + " " + p.bytes()).toList();
    }

    /** SHA-256(timestamp LE, attempt & 3, text, sender key)[0..4] (BaseChatMesh.cpp:466-473). */
    private static byte[] expectedAck(long ts, int attempt, String text, String sender) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        d.update(le32(ts));
        d.update((byte) (attempt & 3));
        d.update(text.getBytes(StandardCharsets.UTF_8));
        d.update(FakeKeys.forName(sender));
        return Arrays.copyOf(d.digest(), 4);
    }

    private static byte[] prefix(String name) {
        return Arrays.copyOf(FakeKeys.forName(name), 6);
    }

    private static byte[] le32(long v) {
        return new byte[] {(byte) v, (byte) (v >> 8), (byte) (v >> 16), (byte) (v >> 24)};
    }

    private static String hex32(long v) {
        return hex(le32(v));
    }

    private static String hex(byte[] b) {
        return HexFormat.of().formatHex(b);
    }
}
