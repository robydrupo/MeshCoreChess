package meshcorechess.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;
import meshcorechess.client.MoveState;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.ScriptedPlayer;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;
import meshcorechess.game.ChainHash;
import meshcorechess.game.GameCodec;
import meshcorechess.game.GameMessage;
import meshcorechess.game.GameMessage.Colour;

/** Playing moves, real clients on fake radios (protocol §5, §6, §8.2, MES-8). */
class PlayMovesTest {

    private static final int E2 = 12, E4 = 28, E7 = 52, E5 = 36, G1 = 6, F3 = 21, F2 = 13, G2 = 14, G4 = 30,
            G8 = 62, F6 = 45;

    private VirtualScheduler scheduler;
    private SimulatedMesh mesh;
    private FakeRadio roccaRadio;
    private FakeRadio colleRadio;

    @BeforeEach
    void radios() {
        scheduler = new VirtualScheduler(1_767_225_600_000L);
        mesh = new SimulatedMesh();
        roccaRadio = new FakeRadio("Rocca", scheduler, mesh);
        colleRadio = new FakeRadio("Colle", scheduler, mesh);
    }

    @Test
    void oneMessageAndOneAckPerPlyAndNothingWhileAPlayerThinks() {
        neighbours();
        Client rocca = client(roccaRadio, 1);
        Client colle = client(colleRadio, 2);
        start(rocca, colle, Colour.WHITE);
        int mark = mesh.airLog().size();
        rocca.play("Colle", E2, E4, (char) 0);
        travel();
        colle.play("Rocca", E7, E5, (char) 0);
        travel();
        rocca.play("Colle", G1, F3, (char) 0);
        travel();
        assertEquals(List.of("Rocca DM direct 22", "Colle ACK direct 8", "Colle DM direct 22", "Rocca ACK direct 8",
                "Rocca DM direct 22", "Colle ACK direct 8"), log().subList(mark, log().size()));
        int before = mesh.airLog().size();
        scheduler.advance(3_600_000); // Colle thinks for an hour
        assertEquals(before, mesh.airLog().size());
    }

    @Test
    void theFirstMessageFloodsAndEverythingAfterGoesDirect() {
        roccaRadio.addContact("Colle"); // in range, no route known yet
        colleRadio.addContact("Rocca");
        Client rocca = client(roccaRadio, 1);
        Client colle = client(colleRadio, 2);
        start(rocca, colle, Colour.WHITE);
        rocca.play("Colle", E2, E4, (char) 0);
        travel();
        assertEquals(List.of("Rocca DM flood 22", "Colle PATH flood 22", "Rocca PATH direct 22",
                "Colle DM direct 22", "Rocca ACK direct 8", "Rocca DM direct 22", "Colle ACK direct 8"), log());
        assertEquals(MoveState.DELIVERED, rocca.myMoveState("Colle"));
    }

    @Test
    void aNormalStartEndsWithTheFirstMoveAndItsAck() {
        neighbours();
        Client rocca = client(roccaRadio, 1);
        Client colle = client(colleRadio, 2);
        start(rocca, colle, Colour.WHITE);
        rocca.play("Colle", E2, E4, (char) 0);
        travel();
        assertEquals(List.of("Rocca DM direct 22", "Colle ACK direct 8", "Colle DM direct 22", "Rocca ACK direct 8",
                "Rocca DM direct 22", "Colle ACK direct 8"), log());
    }

    @Test
    void whenTheAcceptIsLostTheAcceptersFirstMoveStartsTheGame() {
        neighbours();
        Client rocca = client(roccaRadio, 1);
        Client colle = client(colleRadio, 2);
        rocca.invite("Colle", Colour.BLACK); // Colle will play White
        travel();
        for (int i = 0; i < 4; i++) {
            mesh.dropNext("Colle", "DM");
        }
        colle.accept("Rocca"); // lost on the way, all 4 attempts (§7.1)
        scheduler.advance(60_000);
        assertEquals(List.of("Colle"), rocca.invitesSent(), "Rocca still waits");

        assertTrue(colle.play("Rocca", E2, E4, (char) 0));
        travel();
        assertEquals(List.of(), rocca.invitesSent(), "a move for a pending invite = accepted (§8.1)");
        assertEquals("e2-e4", rocca.lastMove("Colle"));
        assertTrue(rocca.games().get(0).yourTurn());
    }

    @Test
    void noMoveIsAcceptedAfterADraw() {
        // after checkmate or stalemate the rules leave no legal move anyway; after a draw rule there are some
        neighbours();
        Client rocca = client(roccaRadio, 1);
        Client colle = client(colleRadio, 2);
        start(rocca, colle, Colour.WHITE);
        for (int i = 0; i < 2; i++) {
            rocca.play("Colle", G1, F3, (char) 0);
            travel();
            colle.play("Rocca", G8, F6, (char) 0);
            travel();
            rocca.play("Colle", F3, G1, (char) 0);
            travel();
            colle.play("Rocca", F6, G8, (char) 0);
            travel();
        }
        assertEquals("Draw by threefold repetition", rocca.result("Colle"));
        int before = mesh.airLog().size();
        assertFalse(rocca.play("Colle", E2, E4, (char) 0), "a legal move, but the game is over");
        travel();
        assertEquals(before, mesh.airLog().size());
    }

    @Test
    void aMoveThatDoesNotFitShowsThatTheBoardsDiffer() {
        neighbours();
        ScriptedPlayer colle = new ScriptedPlayer(colleRadio, scheduler, List.of("Rocca"),
                (from, text) -> text.startsWith("~I") ? "~A" + text.substring(2, 4) + "A" : null);
        Client rocca = client(roccaRadio, 1);
        rocca.invite("Colle", Colour.WHITE);
        travel();
        rocca.play("Colle", E2, E4, (char) 0);
        travel();
        String game = colle.received().get(0).substring(2, 4);
        // Colle's reply e7-e5 with a checksum that does not follow Rocca's history
        String wrongCheck = ChainHash.start("Zz", Colour.WHITE).check();
        colle.send("Rocca", GameCodec.encode(new GameMessage.Move(game, 2, E7, E5, (char) 0, wrongCheck, false)));
        travel();
        assertTrue(rocca.notices().contains("Your board differs from Colle's"), "Rocca sees " + rocca.notices());
        assertEquals("e2-e4", rocca.lastMove("Colle"), "not applied");
    }

    @Test
    void theSameMoveTwiceIsIgnoredQuietly() {
        neighbours();
        ScriptedPlayer colle = new ScriptedPlayer(colleRadio, scheduler, List.of("Rocca"),
                (from, text) -> text.startsWith("~I") ? "~A" + text.substring(2, 4) + "A" : null);
        Client rocca = client(roccaRadio, 1);
        rocca.invite("Colle", Colour.BLACK); // Colle (scripted) plays White
        travel();
        String game = colle.received().get(0).substring(2, 4);
        String move = GameCodec.encode(new GameMessage.Move(game, 1, E2, E4, (char) 0,
                ChainHash.start(game, Colour.BLACK).then(E2, E4, (char) 0).check(), false));
        colle.send("Rocca", move);
        travel();
        colle.send("Rocca", move); // a retry whose first attempt had arrived (new timestamp)
        travel();
        assertEquals("e2-e4", rocca.lastMove("Colle"));
        assertTrue(rocca.games().get(0).yourTurn(), "applied once: still Rocca's turn");
        assertEquals(List.of(), rocca.notices(), "no alarm");
    }

    private void neighbours() {
        roccaRadio.addNeighbour("Colle");
        colleRadio.addNeighbour("Rocca");
    }

    private void start(Client inviter, Client invitee, Colour inviterColour) {
        inviter.invite("Colle", inviterColour);
        travel();
        invitee.accept("Rocca");
        travel();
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

    private List<String> log() {
        return mesh.airLog().stream().map(p -> p.from() + " " + p.kind() + " " + p.route() + " " + p.bytes()).toList();
    }
}
