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
import meshcorechess.fake.RawApp;
import meshcorechess.fake.ScriptedPlayer;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;
import meshcorechess.game.ChainHash;
import meshcorechess.game.GameCodec;
import meshcorechess.game.GameMessage;
import meshcorechess.game.GameMessage.Colour;

/** Nudges on fake radios that are neighbours (protocol §6 rule 5, §7.4, MES-12). */
class NudgeTest {

    private static final int E2 = 12, E4 = 28;
    private static final long HOUR = 3_600_000;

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
    void aMoveDroppedFromAFullQueueIsRecoveredByTheNudgeInFourPackets() {
        Client rocca = client(roccaRadio, 1);
        Client colle = client(colleRadio, 2);
        start(rocca, colle);
        // Colle's app is closed; Giulia's 16 messages fill Colle's radio queue (MyMesh.h:62)
        FakeRadio giulia = new FakeRadio("Giulia", scheduler, mesh);
        giulia.addNeighbour("Colle");
        colleRadio.addNeighbour("Giulia");
        RawApp giuliaApp = new RawApp(giulia);
        scheduler.runUntilIdle();
        colleRadio.disconnectApp();
        for (int i = 0; i < 16; i++) {
            giuliaApp.sendText("Colle", 0, 1_767_230_000L + i, "hi " + i);
        }
        travel();
        assertTrue(rocca.play("Colle", E2, E4, (char) 0)); // ACKed, then dropped: the queue is full
        travel();
        assertEquals(MoveState.DELIVERED, rocca.myMoveState("Colle"));
        colle.connect();
        travel();
        assertEquals(null, colle.lastMove("Rocca"), "lost");

        scheduler.advance(HOUR);
        int mark = mesh.airLog().size();
        rocca.nudge("Colle");
        travel();
        // the K may go out before the radio's ACK of the m, which waits TXT_ACK_DELAY (BaseChatMesh.cpp:10)
        assertEquals(List.of("Colle ACK direct 8", "Colle DM direct 22", "Rocca ACK direct 8", "Rocca DM direct 22"),
                log().subList(mark, log().size()).stream().sorted().toList(), "m and its ACK, K and its ACK");
        assertEquals("e2-e4", colle.lastMove("Rocca"));
        assertEquals(MoveState.SEEN, rocca.myMoveState("Colle"));
        assertTrue(rocca.notices().contains("Seen, Colle to move"));
    }

    @Test
    void aRetriedNudgeIsAnsweredOnce() {
        Client rocca = client(roccaRadio, 1);
        Client colle = client(colleRadio, 2);
        start(rocca, colle);
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        travel();
        scheduler.advance(HOUR);
        int mark = mesh.airLog().size();
        mesh.dropNext("Colle", "ACK"); // the nudge arrives but its ACK is lost: Rocca tries again 3.35 s later
        rocca.nudge("Colle");
        scheduler.advance(60_000);
        List<String> since = log().subList(mark, log().size());
        assertEquals(2, since.stream().filter(l -> l.startsWith("Rocca DM")).count(), "the nudge and its retry");
        assertEquals(1, since.stream().filter(l -> l.startsWith("Colle DM")).count(), "one answer (60 s rule)");
        assertEquals(MoveState.SEEN, rocca.myMoveState("Colle"));
    }

    @Test
    void aStatusOnePlyBehindGetsMyLastMoveOnceMore() {
        ScriptedPlayer colle = scriptedOpponent();
        Client rocca = client(roccaRadio, 1);
        String game = startWithScript(rocca, colle);
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        travel();
        String move = colle.received().get(1);
        colle.send("Rocca", GameCodec.encode(new GameMessage.Status(game, 0, ChainHash.start(game, Colour.WHITE).check())));
        travel();
        assertEquals(List.of(move), colle.received().subList(2, colle.received().size()), "the move again");
    }

    @Test
    void aStatusAtMyPlyMarksMyMoveSeen() {
        ScriptedPlayer colle = scriptedOpponent();
        Client rocca = client(roccaRadio, 1);
        String game = startWithScript(rocca, colle);
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        travel();
        colle.send("Rocca", GameCodec.encode(new GameMessage.Status(game, 1,
                ChainHash.start(game, Colour.WHITE).then(E2, E4, (char) 0).check())));
        travel();
        assertEquals(MoveState.SEEN, rocca.myMoveState("Colle"));
        assertEquals(List.of("Seen, Colle to move"), rocca.notices());
    }

    @Test
    void aStatusThatDoesNotFitMeansTheBoardsDiffer() {
        ScriptedPlayer colle = scriptedOpponent();
        Client rocca = client(roccaRadio, 1);
        String game = startWithScript(rocca, colle);
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        travel();
        colle.send("Rocca", GameCodec.encode(new GameMessage.Status(game, 1, "Zz")));
        travel();
        assertEquals(List.of("Your board differs from Colle's"), rocca.notices());
        assertEquals(MoveState.DELIVERED, rocca.myMoveState("Colle"));
    }

    private ScriptedPlayer scriptedOpponent() {
        return new ScriptedPlayer(colleRadio, scheduler, List.of("Rocca"),
                (from, text) -> text.startsWith("~I") ? "~A" + text.substring(2, 4) + "A" : null);
    }

    private String startWithScript(Client rocca, ScriptedPlayer colle) {
        rocca.invite("Colle", Colour.WHITE);
        travel();
        return colle.received().get(0).substring(2, 4);
    }

    private void start(Client rocca, Client colle) {
        rocca.invite("Colle", Colour.WHITE);
        travel();
        colle.accept("Rocca");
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
