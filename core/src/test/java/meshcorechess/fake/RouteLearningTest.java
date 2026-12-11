package meshcorechess.fake;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HexFormat;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Two radios in range that know no route to each other (MeshCore 0ec90837). The first message floods; the receiver
 * answers with a flooded path return carrying the ACK (BaseChatMesh.cpp:256-264); the sender learns the route,
 * pushes PATH_UPDATED and SEND_CONFIRMED (BaseChatMesh.cpp:364-376, MyMesh.cpp:396-400) and sends a reciprocal
 * path return directly (Mesh.cpp:173-178). After that both sides send direct.
 */
class RouteLearningTest {

    private static final long TS = 1_767_225_700L;

    private VirtualScheduler scheduler;
    private SimulatedMesh mesh;
    private RawApp roccaApp;
    private RawApp colleApp;

    @BeforeEach
    void inRangeWithoutRoutes() {
        scheduler = new VirtualScheduler(1_767_225_600_000L);
        mesh = new SimulatedMesh();
        FakeRadio rocca = new FakeRadio("Rocca", scheduler, mesh);
        FakeRadio colle = new FakeRadio("Colle", scheduler, mesh);
        rocca.addContact("Colle");
        colle.addContact("Rocca");
        roccaApp = new RawApp(rocca);
        colleApp = new RawApp(colle);
        scheduler.runUntilIdle();
    }

    @Test
    void theFirstMessageFloodsAndBothSidesLearnTheRoute() {
        roccaApp.sendText("Colle", 0, TS, "hello");
        scheduler.advance(5_000);

        // est_timeout = 500 + 16 × airtime (MyMesh.cpp:872-874), fictional airtime 100 ms
        assertEquals("0601", roccaApp.frames().get(0).substring(0, 4), "SENT, flood");
        assertEquals("34080000", roccaApp.frames().get(0).substring(12), "timeout 2100 ms");
        assertEquals("81" + key("Colle"), roccaApp.frames().get(1), "PATH_UPDATED for Colle");
        assertEquals("82", roccaApp.frames().get(2).substring(0, 2), "SEND_CONFIRMED");
        assertEquals(List.of("83", "81" + key("Rocca")), colleApp.frames(), "MSG_WAITING, then PATH_UPDATED");
        assertEquals(List.of("Rocca DM flood 22", "Colle PATH flood 22", "Rocca PATH direct 22"), log());

        colleApp.syncNext();
        scheduler.advance(1_000);
        assertEquals("00", colleApp.frames().get(2).substring(20, 22), "received by flood over 0 hops");
    }

    @Test
    void afterTheFirstExchangeBothSidesSendDirect() {
        roccaApp.sendText("Colle", 0, TS, "hello");
        scheduler.advance(5_000);
        int before = mesh.airLog().size();
        colleApp.sendText("Rocca", 0, TS + 1, "hi");
        scheduler.advance(5_000);
        roccaApp.sendText("Colle", 0, TS + 2, "again");
        scheduler.advance(5_000);
        assertEquals(List.of("Colle DM direct 22", "Rocca ACK direct 8", "Rocca DM direct 22", "Colle ACK direct 8"),
                log().subList(before, log().size()));
    }

    private List<String> log() {
        return mesh.airLog().stream().map(p -> p.from() + " " + p.kind() + " " + p.route() + " " + p.bytes()).toList();
    }

    private static String key(String name) {
        return HexFormat.of().formatHex(FakeKeys.forName(name));
    }
}
