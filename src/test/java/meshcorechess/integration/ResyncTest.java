package meshcorechess.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;
import meshcorechess.fake.FakeKeys;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.RawApp;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;
import meshcorechess.game.Board;
import meshcorechess.game.ChainHash;
import meshcorechess.game.GameCodec;
import meshcorechess.game.GameMessage;
import meshcorechess.game.GameMessage.Colour;

/**
 * Boards that differ, on fake radios that are neighbours (protocol §7.6, MES-13). A disagreement comes from a
 * player's old install: a second radio with that player's key.
 */
class ResyncTest {

    private static final int B1 = 1, G1 = 6, E2 = 12, E4 = 28, E5 = 36, E7 = 52, C3 = 18, F3 = 21, H4 = 31, H8 = 63,
            A1 = 0, A5 = 32;

    private VirtualScheduler scheduler;
    private SimulatedMesh mesh;
    private FakeRadio roccaRadio;
    private FakeRadio colleRadio;
    private Client rocca;
    private Client colle;
    private String game;
    private int oldInstalls;

    @BeforeEach
    void playing() {
        scheduler = new VirtualScheduler(1_767_225_600_000L);
        mesh = new SimulatedMesh();
        roccaRadio = new FakeRadio("Rocca", scheduler, mesh);
        colleRadio = new FakeRadio("Colle", scheduler, mesh);
        roccaRadio.addNeighbour("Colle");
        colleRadio.addNeighbour("Rocca");
        rocca = client(roccaRadio, 1);
        colle = client(colleRadio, 2);
        rocca.invite("Colle", Colour.WHITE);
        travel();
        colle.accept("Rocca");
        travel();
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        travel();
        assertTrue(colle.play("Rocca", E7, E5, (char) 0));
        travel();
        game = gameId();
    }

    @Test
    void askingTakesTwoMessagesEachWithItsAck() {
        fromOldInstall("Rocca", "Colle", move(3, A1, A5, "AA"));
        assertTrue(colle.boardFrozen("Rocca"));
        int mark = mesh.airLog().size();
        colle.askForBoard("Rocca");
        travel();
        assertEquals(List.of("Colle ACK direct 8", "Colle DM direct 22", "Rocca ACK direct 8", "Rocca DM direct 70"),
                log().subList(mark, log().size()).stream().sorted().toList(), "Q and its ACK, F and its ACK");
        assertEquals(rocca.position("Colle"), colle.position("Rocca"));
        assertFalse(colle.boardFrozen("Rocca"));
    }

    @Test
    void atTheSamePlyBothKeepTheBoardOfTheLowerKeyPrefix() {
        bothFrozenAtPly3();
        Board roccaBefore = rocca.position("Colle");
        Board colleBefore = colle.position("Rocca");
        rocca.askForBoard("Colle");
        colle.askForBoard("Rocca");
        travel();
        boolean roccaLower = Arrays.compareUnsigned(FakeKeys.forName("Rocca"), 0, 6, FakeKeys.forName("Colle"), 0, 6) < 0;
        Board expected = roccaLower ? roccaBefore : colleBefore;
        assertEquals(expected, rocca.position("Colle"));
        assertEquals(expected, colle.position("Rocca"));
    }

    @Test
    void theHigherPlyWins() {
        // Colle plays Rocca's phantom 2.Nf3 (ply 3); Rocca stays at ply 2 and is frozen by Colle's old install
        fromOldInstall("Rocca", "Colle", move(3, G1, F3, chainAfterE5().then(G1, F3, (char) 0).check()));
        fromOldInstall("Colle", "Rocca", move(3, H8, H4, "AA"));
        fromOldInstall("Rocca", "Colle", move(4, H8, H4, "AA"));
        assertTrue(rocca.boardFrozen("Colle") && colle.boardFrozen("Rocca"));
        Board colleBefore = colle.position("Rocca");
        rocca.askForBoard("Colle");
        colle.askForBoard("Rocca");
        travel();
        assertEquals(colleBefore, rocca.position("Colle"), "ply 3 beats ply 2");
        assertEquals(colleBefore, colle.position("Rocca"));
    }

    @Test
    void aFullBoardNobodyAskedForIsIgnored() {
        Board before = colle.position("Rocca");
        Board start = startBoard();
        fromOldInstall("Rocca", "Colle", GameCodec.encode(
                new GameMessage.FullBoard(game, 2, start, ChainHash.fullBoard(game, 2, start).check())));
        assertEquals(before, colle.position("Rocca"));
    }

    @Test
    void aFullBoardWithTheWrongChecksumIsIgnored() {
        fromOldInstall("Rocca", "Colle", move(3, A1, A5, "AA"));
        Board before = colle.position("Rocca");
        mesh.outOfRange("Rocca", "Colle"); // Colle's Q goes nowhere; the old install answers instead
        colle.askForBoard("Rocca");
        travel();
        Board start = startBoard();
        fromOldInstall("Rocca", "Colle", GameCodec.encode(new GameMessage.FullBoard(game, 2, start, "AA")));
        assertEquals(before, colle.position("Rocca"));
        assertTrue(colle.boardFrozen("Rocca"));
    }

    @Test
    void aRetriedRequestIsAnsweredOnce() {
        fromOldInstall("Rocca", "Colle", move(3, A1, A5, "AA"));
        int mark = mesh.airLog().size();
        mesh.dropNext("Rocca", "ACK"); // Q arrives but its ACK is lost: Colle tries again
        colle.askForBoard("Rocca");
        scheduler.advance(60_000);
        List<String> since = log().subList(mark, log().size());
        assertEquals(2, since.stream().filter(l -> l.startsWith("Colle DM")).count(), "Q and its retry");
        assertEquals(1, since.stream().filter(l -> l.startsWith("Rocca DM")).count(), "one F (60 s rule)");
        assertFalse(colle.boardFrozen("Rocca"));
    }

    /** Rocca's old install sends Colle 2.Nf3 with the right checksum; Rocca plays 2.Nc3; both get frozen. */
    private void bothFrozenAtPly3() {
        fromOldInstall("Rocca", "Colle", move(3, G1, F3, chainAfterE5().then(G1, F3, (char) 0).check()));
        assertTrue(rocca.play("Colle", B1, C3, (char) 0));
        travel();
        fromOldInstall("Colle", "Rocca", move(4, H8, H4, "AA"));
        assertTrue(rocca.boardFrozen("Colle") && colle.boardFrozen("Rocca"));
        assertFalse(rocca.position("Colle").equals(colle.position("Rocca")));
    }

    private ChainHash chainAfterE5() {
        return ChainHash.start(game, Colour.WHITE).then(E2, E4, (char) 0).then(E7, E5, (char) 0);
    }

    private Board startBoard() {
        return meshcorechess.rules.Rules.start().board();
    }

    private String move(int ply, int from, int to, String check) {
        return GameCodec.encode(new GameMessage.Move(game, ply, from, to, (char) 0, check, false));
    }

    private void fromOldInstall(String keyOwner, String to, String text) {
        String name = keyOwner + " (old install " + ++oldInstalls + ")";
        FakeRadio old = FakeRadio.withKeyOf(name, keyOwner, scheduler, mesh);
        old.addNeighbour(to);
        RawApp app = new RawApp(old);
        scheduler.runUntilIdle();
        app.sendText(to, 0, 1_767_240_000L + oldInstalls, text);
        travel();
        mesh.remove(name);
    }

    private String gameId() {
        // CMD_SEND_TXT_MSG: code, txt_type, attempt, timestamp(4), key prefix(6), text (MyMesh.cpp:1121-1129)
        for (byte[] f : roccaRadio.framesFromApp()) {
            if (f[0] == 2 && f.length > 15 && f[13] == '~' && f[14] == 'I') {
                return new String(f, 15, 2, java.nio.charset.StandardCharsets.US_ASCII);
            }
        }
        throw new AssertionError("no invite sent");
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
