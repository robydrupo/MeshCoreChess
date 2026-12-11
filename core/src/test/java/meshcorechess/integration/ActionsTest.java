package meshcorechess.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import meshcorechess.client.Action;
import meshcorechess.client.Client;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.RawApp;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;
import meshcorechess.game.GameCodec;
import meshcorechess.game.GameMessage;
import meshcorechess.game.GameMessage.Colour;

/**
 * The actions a player can take on a game, decided in core so every app enables the same buttons (MES-23), on fake
 * radios that are neighbours. Rocca plays White.
 */
class ActionsTest {

    private static final int E2 = 12, E4 = 28, A1 = 0, A5 = 32;

    private VirtualScheduler scheduler;
    private SimulatedMesh mesh;
    private FakeRadio roccaRadio;
    private Client rocca;
    private Client colle;

    @BeforeEach
    void radios() {
        scheduler = new VirtualScheduler(1_767_225_600_000L);
        mesh = new SimulatedMesh();
        roccaRadio = new FakeRadio("Rocca", scheduler, mesh);
        FakeRadio colleRadio = new FakeRadio("Colle", scheduler, mesh);
        roccaRadio.addNeighbour("Colle");
        colleRadio.addNeighbour("Rocca");
        rocca = client(roccaRadio, 1);
        colle = client(colleRadio, 2);
    }

    @Test
    void withoutAGameThereIsNothingToDo() {
        assertEquals(Set.of(), rocca.actions("Colle"));
        assertEquals(Set.of(), rocca.actions(null));
    }

    @Test
    void aRunningGameCanBeResignedOrADrawOffered() {
        playing();
        assertEquals(Set.of(Action.RESIGN, Action.OFFER_DRAW), rocca.actions("Colle"));
        assertEquals(Set.of(Action.RESIGN, Action.OFFER_DRAW), colle.actions("Rocca"));
    }

    @Test
    void aDrawOfferCanBeAcceptedOrDeclinedAndIsNotOfferedTwice() {
        playing();
        colle.offerDraw("Rocca");
        travel();
        assertEquals(Set.of(Action.RESIGN, Action.OFFER_DRAW, Action.ACCEPT_DRAW, Action.DECLINE_DRAW),
                rocca.actions("Colle"), "the desktop window's rule: the one offered to may offer back");
        assertEquals(Set.of(Action.RESIGN), colle.actions("Rocca"), "Colle's offer is open");
    }

    @Test
    void aFinishedGameCanOnlyBeClosed() {
        playing();
        rocca.act("Colle", Action.RESIGN);
        travel();
        assertEquals("Colle wins by resignation", rocca.result("Colle"));
        assertEquals(Set.of(Action.CLOSE_GAME), rocca.actions("Colle"));
        assertEquals(Set.of(Action.CLOSE_GAME), colle.actions("Rocca"));
        rocca.act("Colle", Action.CLOSE_GAME);
        assertTrue(rocca.games().isEmpty());
    }

    @Test
    void boardsThatDifferAskForTheirBoardOrResignButNoDraw() {
        playing();
        assertTrue(rocca.play("Colle", E2, E4, (char) 0));
        travel();
        String game = gameId();
        fromRoccasOldInstall(GameCodec.encode(new GameMessage.Move(game, 2, A1, A5, (char) 0, "AA", false)));
        assertTrue(colle.boardFrozen("Rocca"));
        assertEquals(Set.of(Action.RESIGN, Action.ASK_FOR_BOARD), colle.actions("Rocca"));
        colle.act("Rocca", Action.ASK_FOR_BOARD);
        travel();
        assertFalse(colle.boardFrozen("Rocca"), "asking took Rocca's board");
    }

    @Test
    void theButtonsSayWhatTheDesktopWindowSaid() {
        assertEquals(List.of("Resign", "Offer draw", "Accept draw", "Decline draw", "Nudge", "Retry",
                "Ask for their board", "Close game"), List.of(Action.values()).stream().map(Action::label).toList());
    }

    private void playing() {
        rocca.invite("Colle", Colour.WHITE);
        travel();
        colle.accept("Rocca");
        travel();
    }

    /** A move Rocca's client never sent, from a second radio with Rocca's key (as in ResyncTest). */
    private void fromRoccasOldInstall(String text) {
        FakeRadio old = FakeRadio.withKeyOf("Rocca (old install)", "Rocca", scheduler, mesh);
        old.addNeighbour("Colle");
        RawApp app = new RawApp(old);
        scheduler.runUntilIdle();
        app.sendText("Colle", 0, 1_767_240_000L, text);
        travel();
        mesh.remove("Rocca (old install)");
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
}
