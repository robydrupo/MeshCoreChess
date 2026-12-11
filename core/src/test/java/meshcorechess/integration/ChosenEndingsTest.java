package meshcorechess.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;
import meshcorechess.client.MoveState;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;
import meshcorechess.game.GameMessage.Colour;

/** Resign, draw and abandon on fake radios that are neighbours (protocol §6.2, §7.1, §8.3, MES-11). */
class ChosenEndingsTest {

    private static final int E2 = 12, E4 = 28, E7 = 52, E5 = 36;

    private VirtualScheduler scheduler;
    private SimulatedMesh mesh;
    private Client rocca;
    private Client colle;

    /** Rocca (White) and Colle start a game; nothing played yet. */
    @BeforeEach
    void aGame() {
        scheduler = new VirtualScheduler(1_767_225_600_000L);
        mesh = new SimulatedMesh();
        FakeRadio roccaRadio = new FakeRadio("Rocca", scheduler, mesh);
        FakeRadio colleRadio = new FakeRadio("Colle", scheduler, mesh);
        roccaRadio.addNeighbour("Colle");
        colleRadio.addNeighbour("Rocca");
        rocca = client(roccaRadio, 1);
        colle = client(colleRadio, 2);
        rocca.invite("Colle", Colour.WHITE);
        travel();
        colle.accept("Rocca");
        travel();
        start = scheduler.nowMillis();
    }

    private long start;

    @Test
    void aDrawOfferMadeWhileAMoveIsSendingWaitsForIt() {
        mesh.dropNext("Rocca", "DM"); // the move's first try is lost: it is still sending for 3.35 s
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        rocca.offerDraw("Colle");
        scheduler.advance(1_000);
        assertEquals(List.of("Rocca DM"), sent(), "only the move's first try so far");
        travel();
        assertEquals(MoveState.DELIVERED, rocca.myMoveState("Colle"));
        assertEquals(List.of("Rocca DM", "Rocca DM", "Rocca DM"), sent(), "move retry, then the offer");
        assertTrue(colle.drawOffered("Rocca"), "the offer arrived after the move");
        assertEquals("e2-e4", colle.lastMove("Rocca"));
    }

    @Test
    void aMessageWaitingBehindANotDeliveredMoveGoesAfterRetry() {
        mesh.remove("Colle");
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        rocca.resign("Colle");
        scheduler.advance(60_000);
        assertEquals(4, sent().size(), "the move's 4 tries, the R waits");
        assertEquals(MoveState.NOT_DELIVERED, rocca.myMoveState("Colle"));
        mesh.restore("Colle");
        rocca.retry("Colle");
        scheduler.advance(60_000);
        assertEquals(6, sent().size(), "the move again, then the R");
        assertEquals("Colle wins by resignation", colle.result("Rocca"));
        assertEquals("e2-e4", colle.lastMove("Rocca"));
    }

    @Test
    void bothResignAtTheSamePlyThePlayerToMoveResigned() {
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        travel();
        // ply 1: Colle (Black) is to move; both resign at the same moment
        rocca.resign("Colle");
        colle.resign("Rocca");
        travel();
        assertEquals("Rocca wins by resignation", rocca.result("Colle"));
        assertEquals("Rocca wins by resignation", colle.result("Rocca"));
    }

    @Test
    void bothResignAtDifferentPliesTheLowerPlyResignedFirst() {
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        travel();
        // Colle resigns at ply 1; Rocca's move... Rocca cannot move at ply 1, so Colle moves first:
        assertTrue(colle.play("Rocca", E7, E5, (char) 0));
        colle.resign("Rocca"); // waits for the move: R at ply 2
        rocca.resign("Colle"); // R at ply 1, before Colle's move arrives
        travel();
        // Rocca resigned at ply 1 (lower): Colle's move is not counted, Colle's R comes after the end
        assertEquals("Colle wins by resignation", rocca.result("Colle"));
        assertEquals("Colle wins by resignation", colle.result("Rocca"));
    }

    @Test
    void aResignationAndAMoveSentApartStillCross() {
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        travel();
        mesh.delayNext("Rocca", "DM", 400); // Rocca's R is still on its way when Colle moves 300 ms later
        rocca.resign("Colle");
        scheduler.advance(300);
        assertTrue(colle.play("Rocca", E7, E5, (char) 0), "Colle has not received the R yet");
        travel();
        assertEquals("Colle wins by resignation", rocca.result("Colle"));
        assertEquals("Colle wins by resignation", colle.result("Rocca"));
        assertEquals("e7-e5", rocca.notCounted("Colle"));
        assertEquals("e7-e5", colle.notCounted("Rocca"));
    }

    private List<String> sent() {
        return mesh.airLog().stream().filter(a -> a.timeMillis() >= start && a.from().equals("Rocca")
                && a.kind().equals("DM")).map(a -> a.from() + " " + a.kind()).toList();
    }

    private Client client(FakeRadio radio, long seed) {
        Client c = new Client(radio.link(), scheduler, new Random(seed));
        c.connect();
        scheduler.runUntilIdle();
        return c;
    }

    private void travel() {
        scheduler.advance(10_000);
    }
}
