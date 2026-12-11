package meshcorechess.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;
import meshcorechess.client.MoveState;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.MemoryGameStore;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;
import meshcorechess.game.GameMessage.Colour;

/** After a game on the fake radios (MES-20): close, and a whole rematch. */
class AfterGameTest {

    private static final int F2 = 13, F3 = 21, E7 = 52, E5 = 36, G2 = 14, G4 = 30, D8 = 59, H4 = 31, E2 = 12, E4 = 28;

    private VirtualScheduler scheduler;
    private MemoryGameStore roccaStore;
    private MemoryGameStore colleStore;
    private Client rocca;
    private Client colle;

    /** Fool's mate: Rocca (White) is mated. */
    @BeforeEach
    void aFinishedGame() {
        scheduler = new VirtualScheduler(1_767_225_600_000L);
        SimulatedMesh mesh = new SimulatedMesh();
        FakeRadio roccaRadio = new FakeRadio("Rocca", scheduler, mesh);
        FakeRadio colleRadio = new FakeRadio("Colle", scheduler, mesh);
        roccaRadio.addNeighbour("Colle");
        colleRadio.addNeighbour("Rocca");
        roccaStore = new MemoryGameStore();
        colleStore = new MemoryGameStore();
        rocca = new Client(roccaRadio.link(), scheduler, new Random(1), roccaStore,
                meshcorechess.client.Log.none());
        colle = new Client(colleRadio.link(), scheduler, new Random(2), colleStore,
                meshcorechess.client.Log.none());
        rocca.connect();
        colle.connect();
        scheduler.runUntilIdle();
        rocca.invite("Colle", Colour.WHITE);
        travel();
        colle.accept("Rocca");
        travel();
        int[][] moves = {{F2, F3}, {E7, E5}, {G2, G4}, {D8, H4}};
        for (int i = 0; i < moves.length; i++) {
            assertTrue((i % 2 == 0 ? rocca : colle).play(i % 2 == 0 ? "Colle" : "Rocca", moves[i][0], moves[i][1],
                    (char) 0));
            travel();
        }
        assertEquals("Checkmate, Black wins", rocca.result("Colle"));
        assertEquals("Checkmate, Black wins", colle.result("Rocca"));
    }

    @Test
    void aRematchReplacesTheFinishedGameOnBothSidesAndIsPlayable() {
        String oldFile = roccaStore.files().keySet().iterator().next();
        rocca.invite("Colle", Colour.BLACK);
        travel();
        assertEquals(1, colle.games().size(), "Colle still has the finished game to review until accepting");
        colle.accept("Rocca");
        travel();
        assertEquals(1, rocca.games().size());
        assertEquals(1, colle.games().size());
        assertNull(rocca.result("Colle"), "a new game, not the finished one");
        assertEquals(Colour.BLACK, rocca.games().get(0).yourColour());
        assertEquals(1, roccaStore.files().size());
        assertEquals(1, colleStore.files().size());
        assertNotEquals(oldFile, roccaStore.files().keySet().iterator().next(), "a new game ID");
        assertTrue(colle.play("Rocca", E2, E4, (char) 0), "Colle is White now");
        travel();
        assertEquals("e2-e4", rocca.lastMove("Colle"));
        assertEquals(MoveState.DELIVERED, colle.myMoveState("Rocca"));
    }

    @Test
    void closingOnlyRemovesAFinishedGame() {
        rocca.closeGame("Colle");
        assertEquals(List.of(), rocca.games());
        assertEquals(0, roccaStore.files().size());
        assertEquals(1, colle.games().size(), "the opponent keeps theirs");
    }

    @Test
    void aRunningGameCannotBeClosedNorRematched() {
        rocca.invite("Colle", Colour.WHITE);
        travel();
        colle.accept("Rocca");
        travel();
        colle.invite("Rocca", Colour.WHITE); // the new game is running: Busy, nothing sent
        rocca.closeGame("Colle");
        assertEquals(1, rocca.games().size());
        assertNull(rocca.result("Colle"));
        assertTrue(colle.notices().contains("Busy"));
    }

    private void travel() {
        scheduler.advance(10_000);
    }
}
