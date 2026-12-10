package meshcorechess.fake;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HexFormat;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Rocca and Colle out of range of each other, linked by two repeaters (MeshCore 0ec90837). Repeaters forward a
 * flood once, appending their 1-byte hash (Mesh.cpp:345-350), and forward a direct packet when they are the next hop,
 * removing themselves from the path (Mesh.cpp:78-104, 334-341). Companions do not forward (allowPacketForward,
 * companion MyMesh.cpp:474, repeat off).
 */
class MeshTopologyTest {

    private static final long TS = 1_767_225_700L;

    private VirtualScheduler scheduler;
    private SimulatedMesh mesh;
    private FakeRadio rocca;
    private FakeRadio colle;
    private RawApp roccaApp;
    private RawApp colleApp;

    @BeforeEach
    void twoRepeatersBetween() {
        scheduler = new VirtualScheduler(1_767_225_600_000L);
        mesh = new SimulatedMesh();
        rocca = new FakeRadio("Rocca", scheduler, mesh);
        colle = new FakeRadio("Colle", scheduler, mesh);
        new FakeRepeater("Repeater A", scheduler, mesh);
        new FakeRepeater("Repeater B", scheduler, mesh);
        mesh.outOfRange("Rocca", "Colle");
        mesh.outOfRange("Repeater A", "Repeater B");
        roccaApp = new RawApp(rocca);
        colleApp = new RawApp(colle);
        scheduler.runUntilIdle();
    }

    @Test
    void aDirectMessageTravelsThroughTheRepeaterOnItsPath() {
        rocca.addContactVia("Colle", "Repeater A");
        colle.addContactVia("Rocca", "Repeater A");
        roccaApp.sendText("Colle", 0, TS, "hello");
        scheduler.advance(5_000);
        assertEquals(List.of("Rocca DM direct 23", "Repeater A DM direct 22", "Colle ACK direct 9",
                "Repeater A ACK direct 8"), log(), "one byte of path per hop still to go");
        assertTrue(roccaApp.frames().get(1).startsWith("82"), "SEND_CONFIRMED");
        assertEquals(List.of("83"), colleApp.frames());
    }

    @Test
    void aFloodGoesThroughBothRepeatersAndTheRouteIsLearned() {
        rocca.addContact("Colle");
        colle.addContact("Rocca");
        roccaApp.sendText("Colle", 0, TS, "hello");
        scheduler.advance(5_000);
        assertEquals(List.of("Rocca DM flood 22", "Repeater A DM flood 23", "Repeater B DM flood 23"),
                log().subList(0, 3), "each repeater adds its hash");
        assertEquals(List.of("83", "81" + key("Rocca")), colleApp.frames(), "delivered once, then the route back");
        assertTrue(roccaApp.frames().contains("81" + key("Colle")), "PATH_UPDATED");
        assertTrue(roccaApp.frames().stream().anyMatch(f -> f.startsWith("82")), "SEND_CONFIRMED");

        int before = mesh.airLog().size();
        roccaApp.sendText("Colle", 0, TS + 1, "again");
        scheduler.advance(5_000);
        assertEquals("Rocca DM direct 23", log().get(before), "now direct, one hop");
    }

    @Test
    void aGoneRepeaterBreaksTheDirectPath() {
        rocca.addContactVia("Colle", "Repeater A");
        colle.addContactVia("Rocca", "Repeater A");
        mesh.remove("Repeater A");
        roccaApp.sendText("Colle", 0, TS, "hello");
        scheduler.advance(5_000);
        assertEquals(List.of("Rocca DM direct 23"), log(), "nobody forwards it");
        assertEquals(1, roccaApp.frames().size(), "SENT only");
    }

    @Test
    void resetPathMakesTheNextMessageFlood() {
        rocca.addContactVia("Colle", "Repeater A");
        colle.addContactVia("Rocca", "Repeater A");
        roccaApp.resetPath("Colle");
        scheduler.runUntilIdle();
        assertEquals(List.of("00"), roccaApp.frames(), "OK (MyMesh.cpp:1308-1315)");
        roccaApp.sendText("Colle", 0, TS, "hello");
        scheduler.advance(5_000);
        assertEquals("Rocca DM flood 22", log().get(0));
    }

    @Test
    void aRadioOutOfRangeHearsNothing() {
        rocca.addContactVia("Colle", "Repeater A");
        colle.addContactVia("Rocca", "Repeater A");
        mesh.remove("Colle");
        roccaApp.sendText("Colle", 0, TS, "hello");
        scheduler.advance(5_000);
        assertEquals(List.of(), colleApp.frames());
        assertEquals(1, roccaApp.frames().size(), "SENT only");
    }

    @Test
    void aFullPacketTableIsAnErrorAndNothingIsSent() {
        rocca.addContactVia("Colle", "Repeater A");
        rocca.failNextSends(2);
        roccaApp.sendText("Colle", 0, TS, "hello");
        roccaApp.sendText("Colle", 0, TS + 1, "hello");
        roccaApp.sendText("Colle", 0, TS + 2, "hello");
        scheduler.runUntilIdle();
        List<String> f = roccaApp.frames();
        assertEquals(List.of("0103", "0103"), f.subList(0, 2), "ERR_CODE_TABLE_FULL (MyMesh.cpp:137, 1144-1145)");
        assertTrue(f.get(2).startsWith("06"), "then SENT");
        assertEquals(List.of("Rocca DM direct 23"), log());
    }

    @Test
    void anAckCanBeHeldBack() {
        rocca.addContactVia("Colle", "Repeater A");
        colle.addContactVia("Rocca", "Repeater A");
        mesh.delayNext("Repeater A", "ACK", 3_000);
        roccaApp.sendText("Colle", 0, TS, "hello");
        scheduler.advance(2_000);
        assertEquals(1, roccaApp.frames().size(), "not confirmed yet");
        scheduler.advance(3_000);
        assertTrue(roccaApp.frames().get(1).startsWith("82"), "confirmed late");
    }

    private List<String> log() {
        return mesh.airLog().stream().map(p -> p.from() + " " + p.kind() + " " + p.route() + " " + p.bytes()).toList();
    }

    private static String key(String name) {
        return HexFormat.of().formatHex(FakeKeys.forName(name));
    }
}
