package meshcorechess.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;
import meshcorechess.client.MoveState;
import meshcorechess.fake.ClientProcess;
import meshcorechess.fake.FakeKeys;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.MemoryGameStore;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;
import meshcorechess.game.GameMessage.Colour;

/** Saved games on the fake radios (protocol §7.3, §11, MES-15). Rocca's client can be killed and started again. */
class SavedGamesTest {

    private static final int E2 = 12, E4 = 28, E7 = 52, E5 = 36;

    private VirtualScheduler scheduler;
    private SimulatedMesh mesh;
    private FakeRadio roccaRadio;
    private MemoryGameStore roccaStore;
    private ClientProcess roccaProcess;
    private Client rocca;
    private Client colle;

    @BeforeEach
    void playing() {
        scheduler = new VirtualScheduler(1_767_225_600_000L);
        mesh = new SimulatedMesh();
        roccaRadio = new FakeRadio("Rocca", scheduler, mesh);
        FakeRadio colleRadio = new FakeRadio("Colle", scheduler, mesh);
        roccaRadio.addNeighbour("Colle");
        colleRadio.addNeighbour("Rocca");
        roccaStore = new MemoryGameStore();
        rocca = startRocca();
        colle = new Client(colleRadio.link(), scheduler, new Random(2));
        colle.connect();
        scheduler.runUntilIdle();
        rocca.invite("Colle", Colour.WHITE);
        travel();
        colle.accept("Rocca");
        travel();
    }

    @Test
    void killedBetweenSavedAndHandedOverTheMoveGoesOnAirOnceAfterTheRestart() {
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        roccaProcess.kill(); // saved; the frame has not reached the radio
        travel();
        int mark = mesh.airLog().size();
        rocca = startRocca();
        travel();
        assertEquals(List.of("Rocca DM direct 22", "Colle ACK direct 8"), log().subList(mark, log().size()));
        assertEquals(MoveState.DELIVERED, rocca.myMoveState("Colle"));
        assertEquals("e2-e4", colle.lastMove("Rocca"));
    }

    @Test
    void aMessageStillBeingSentResumesFromItsSavedAttempt() {
        mesh.outOfRange("Rocca", "Colle");
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        scheduler.advance(8_000); // attempts 0 and 1 got no ACK (3.35 s each): attempt 2 is out
        assertEquals(List.of(0, 1, 2), moveAttempts());
        roccaProcess.kill();
        mesh.restore("Rocca");
        mesh.restore("Colle");
        travel();
        int before = moveAttempts().size();
        rocca = startRocca();
        travel();
        assertEquals(2, moveAttempts().get(before), "the 4-attempt limit holds across restarts");
    }

    @Test
    void aMoveNotDeliveredCanBeRetriedAfterARestart() {
        mesh.remove("Colle");
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        scheduler.advance(120_000);
        assertEquals(MoveState.NOT_DELIVERED, rocca.myMoveState("Colle"));
        roccaProcess.kill();
        mesh.restore("Colle");
        int mark = mesh.airLog().size();
        rocca = startRocca();
        travel();
        assertEquals(mark, mesh.airLog().size(), "nothing sent on its own");
        assertEquals(MoveState.NOT_DELIVERED, rocca.myMoveState("Colle"));
        assertTrue(rocca.canRetry("Colle"));
        rocca.retry("Colle");
        travel();
        assertEquals(MoveState.DELIVERED, rocca.myMoveState("Colle"));
        assertEquals("e2-e4", colle.lastMove("Rocca"));
    }

    @Test
    void theSavedFileIsTextAPersonCanRead() {
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        travel();
        assertTrue(colle.play("Rocca", E7, E5, (char) 0));
        travel();
        assertEquals(1, roccaStore.files().size());
        String file = roccaStore.files().keySet().iterator().next();
        String text = new String(roccaStore.files().get(file), StandardCharsets.UTF_8);
        String prefix = HexFormat.of().formatHex(FakeKeys.forName("Colle"), 0, 6);
        assertTrue(file.startsWith(prefix + "-"), file);
        for (String line : List.of("format: 1", "opponent key prefix: " + prefix, "you play: white",
                "start: standard", "moves: e2-e4 e7-e5", "ended: no", "my last move: seen")) {
            assertTrue(text.contains(line + "\n"), "missing \"" + line + "\" in:\n" + text);
        }
    }

    private Client startRocca() {
        roccaProcess = new ClientProcess(scheduler, roccaRadio.link());
        Client c = new Client(roccaProcess.link(), roccaProcess.scheduler(), new Random(1), roccaStore,
                line -> { });
        c.connect();
        scheduler.runUntilIdle();
        return c;
    }

    /** The attempt byte of each CMD_SEND_TXT_MSG carrying a move (MyMesh.cpp:1121-1129). */
    private List<Integer> moveAttempts() {
        return roccaRadio.framesFromApp().stream()
                .filter(f -> f[0] == 2 && new String(f, 13, f.length - 13, StandardCharsets.UTF_8).startsWith("~M"))
                .map(f -> (int) f[2]).toList();
    }

    private void travel() {
        scheduler.advance(10_000);
    }

    private List<String> log() {
        return mesh.airLog().stream().map(p -> p.from() + " " + p.kind() + " " + p.route() + " " + p.bytes()).toList();
    }
}
