package meshcorechess.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import meshcorechess.client.ChatLine;
import meshcorechess.client.Client;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.ScriptedPlayer;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;
import meshcorechess.game.ChainHash;
import meshcorechess.game.GameCodec;
import meshcorechess.game.GameMessage;
import meshcorechess.game.GameMessage.Colour;

/** Receiving, real clients on fake radios that are neighbours (protocol §6, MES-10). */
class ReceivingTest {

    private static final int F2 = 13, F3 = 21, E7 = 52, E5 = 36, G2 = 14, G4 = 30, D8 = 59, H4 = 31, E2 = 12,
            E4 = 28;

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
        roccaRadio.addNeighbour("Colle");
        colleRadio.addNeighbour("Rocca");
    }

    @Test
    void aLostAckMeansTwoAcksFromTheReceiverAndNothingElse() {
        Client rocca = client(roccaRadio, 1);
        Client colle = client(colleRadio, 2);
        rocca.invite("Colle", Colour.WHITE);
        travel();
        colle.accept("Rocca");
        travel();
        int mark = mesh.airLog().size();
        mesh.dropNext("Colle", "ACK");
        rocca.play("Colle", E2, E4, (char) 0);
        scheduler.advance(60_000);
        assertEquals(List.of("Colle ACK", "Colle ACK"), mesh.airLog().subList(mark, mesh.airLog().size()).stream()
                .filter(a -> a.from().equals("Colle")).map(a -> a.from() + " " + a.kind()).toList());
        assertEquals("e2-e4", colle.lastMove("Rocca"));
        assertEquals(List.of(), colle.notices());
    }

    @Test
    void threeStaleMovesInTenMinutesGetOneGameNotFoundAndAnotherAfterAnHour() {
        ScriptedPlayer rocca = scripted(roccaRadio, "Colle");
        Client colle = client(colleRadio, 2);
        for (int i = 0; i < 3; i++) {
            rocca.send("Colle", staleMove(5 + 2 * i));
            scheduler.advance(4 * 60_000);
        }
        assertEquals(List.of("~XZzu"), rocca.received(), "one X within 10 minutes");
        assertEquals(1, mesh.airLog().stream().filter(a -> a.from().equals("Colle") && a.kind().equals("DM")).count());
        scheduler.advance(3_600_000);
        rocca.send("Colle", staleMove(11));
        travel();
        assertEquals(List.of("~XZzu", "~XZzu"), rocca.received(), "an hour later, one more");
        assertEquals(List.of(), colle.games());
    }

    @Test
    void gameNotFoundIsNeverAnsweredWithGameNotFound() {
        ScriptedPlayer rocca = scripted(roccaRadio, "Colle");
        client(colleRadio, 2);
        rocca.send("Colle", "~XZzu");
        travel();
        assertEquals(List.of(), rocca.received(), "no loop between two clients");
    }

    @Test
    void afterTheEndARetryOfTheLastMoveIsQuietButANewMoveIsNotFound() {
        // Rocca (client, White) loses to the fool's mate played by Colle (script)
        ScriptedPlayer colle = new ScriptedPlayer(colleRadio, scheduler, List.of("Rocca"),
                (from, text) -> text.startsWith("~I") ? "~A" + text.substring(2, 4) + "A" : null);
        Client rocca = client(roccaRadio, 1);
        rocca.invite("Colle", Colour.WHITE);
        travel();
        String game = colle.received().get(0).substring(2, 4);
        ChainHash chain = ChainHash.start(game, Colour.WHITE);
        assertTrue(rocca.play("Colle", F2, F3, (char) 0));
        travel();
        chain = chain.then(F2, F3, (char) 0).then(E7, E5, (char) 0);
        colle.send("Rocca", move(game, 2, E7, E5, chain));
        travel();
        assertTrue(rocca.play("Colle", G2, G4, (char) 0));
        travel();
        chain = chain.then(G2, G4, (char) 0).then(D8, H4, (char) 0);
        String mate = move(game, 4, D8, H4, chain);
        colle.send("Rocca", mate);
        travel();
        assertEquals("Checkmate, Black wins", rocca.result("Colle"));
        int before = colle.received().size();

        colle.send("Rocca", mate); // a retry whose first attempt arrived
        travel();
        assertEquals(before, colle.received().size(), "a duplicate of the final move: no reply");

        colle.send("Rocca", move(game, 6, E5, 28, chain.then(E2, E4, (char) 0)));
        travel();
        assertEquals(List.of("~X" + game + "u"), colle.received().subList(before, colle.received().size()),
                "a new move after the end: game not found (§6 rule 2)");
    }

    @Test
    void chatTheRadioCannotCarryIsRefused() {
        Client rocca = client(roccaRadio, 1);
        int mark = mesh.airLog().size();
        assertFalse(rocca.sendChat("Colle", "x".repeat(161)), "over 160 bytes");
        assertFalse(rocca.sendChat("Colle", "a\0b"), "a 0x00 byte");
        assertFalse(rocca.sendChat("Colle", ""), "empty");
        assertFalse(rocca.sendChat("Giulia", "hi"), "not a contact");
        assertFalse(rocca.sendChat("Colle", "é".repeat(81)), "162 bytes in UTF-8");
        travel();
        assertEquals(mark, mesh.airLog().size(), "nothing sent");
        assertEquals(List.of(), rocca.chat("Colle"));
        assertTrue(rocca.sendChat("Colle", "x".repeat(160)), "exactly 160 bytes");
        assertEquals(List.of(new ChatLine(true, "x".repeat(160))), rocca.chat("Colle"));
    }

    private static String staleMove(int ply) {
        return GameCodec.encode(new GameMessage.Move("Zz", ply, E2, E4, (char) 0, "AA", false));
    }

    private static String move(String game, int ply, int from, int to, ChainHash after) {
        return GameCodec.encode(new GameMessage.Move(game, ply, from, to, (char) 0, after.check(), false));
    }

    private ScriptedPlayer scripted(FakeRadio radio, String contact) {
        ScriptedPlayer p = new ScriptedPlayer(radio, scheduler, List.of(contact), (from, text) -> null);
        scheduler.runUntilIdle();
        return p;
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
