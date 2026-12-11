package meshcorechess.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;
import meshcorechess.client.MoveInput;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;
import meshcorechess.game.GameMessage.Colour;

/**
 * Moves made by tapping squares, decided in core so every app's board behaves alike (MES-23): pick a piece, then
 * where it goes; a promotion waits for the player's choice. The desktop window's rules. Rocca plays White.
 */
class MoveInputTest {

    private static final int NONE = -1;
    private static final int A2 = 8, B1 = 1, C3 = 18, E2 = 12, E4 = 28, E5 = 36, E7 = 52, G1 = 6, F3 = 21, B7 = 49,
            A8 = 56;
    private static final int WHITE_PAWN = 1, WHITE_QUEEN = 5;

    private VirtualScheduler scheduler;
    private Client rocca;
    private Client colle;
    private MoveInput input;

    @BeforeEach
    void playing() {
        scheduler = new VirtualScheduler(1_767_225_600_000L);
        SimulatedMesh mesh = new SimulatedMesh();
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
        input = new MoveInput(rocca);
    }

    @Test
    void aTapOnMyPiecePicksItAndASecondTapPutsItDown() {
        input.tap("Colle", E2);
        assertEquals(E2, input.selected());
        input.tap("Colle", E2);
        assertEquals(NONE, input.selected());
    }

    @Test
    void aTapOnAnEmptySquareOrTheirPiecePicksNothing() {
        input.tap("Colle", E4);
        assertEquals(NONE, input.selected());
        input.tap("Colle", E7);
        assertEquals(NONE, input.selected());
    }

    @Test
    void pickThenWhereItGoesPlaysTheMove() {
        input.tap("Colle", E2);
        input.tap("Colle", E4);
        assertEquals(NONE, input.selected());
        assertEquals(List.of("e2-e4"), rocca.review("Colle"));
    }

    @Test
    void anIllegalTargetPlaysNothingAndPicksNothing() {
        input.tap("Colle", E2);
        input.tap("Colle", E5);
        assertEquals(NONE, input.selected());
        assertEquals(List.of(), rocca.review("Colle"));
    }

    @Test
    void aTapOnAnotherOfMyPiecesPicksThatOneInstead() {
        input.tap("Colle", G1);
        input.tap("Colle", B1);
        assertEquals(B1, input.selected());
        input.tap("Colle", C3);
        assertEquals(List.of("b1-c3"), rocca.review("Colle"));
    }

    @Test
    void aFinishedGameTakesNoTaps() {
        rocca.resign("Colle");
        travel();
        input.tap("Colle", E2);
        assertEquals(NONE, input.selected());
    }

    @Test
    void aPromotionWaitsForTheChoiceThenPlaysIt() {
        toAPawnOnB7();
        input.tap("Colle", B7);
        input.tap("Colle", A8);
        assertTrue(input.promotionPending());
        assertEquals(8, rocca.review("Colle").size(), "nothing played until the choice");
        input.promote("Colle", 'q');
        assertFalse(input.promotionPending());
        assertEquals("b7-a8=q", rocca.lastMove("Colle"));
        assertEquals(WHITE_QUEEN, rocca.position("Colle").squares()[A8]);
    }

    @Test
    void noChoiceCancelsThePromotion() {
        toAPawnOnB7();
        input.tap("Colle", B7);
        input.tap("Colle", A8);
        input.promote("Colle", (char) 0);
        assertFalse(input.promotionPending());
        assertEquals(NONE, input.selected());
        assertEquals(8, rocca.review("Colle").size());
        assertEquals(WHITE_PAWN, rocca.position("Colle").squares()[B7]);
    }

    @Test
    void aPawnMoveNotToTheLastRankIsNoPromotion() {
        input.tap("Colle", A2);
        input.tap("Colle", A2 + 16);
        assertFalse(input.promotionPending());
        assertEquals(List.of("a2-a4"), rocca.review("Colle"));
    }

    /** 1.a4 b5 2.axb5 a6 3.bxa6 Bb7 4.axb7 Nc6: White's pawn on b7 can take the rook on a8 and promote. */
    private void toAPawnOnB7() {
        String[] moves = {"a2-a4", "b7-b5", "a4-b5", "a7-a6", "b5-a6", "c8-b7", "a6-b7", "b8-c6"};
        for (int i = 0; i < moves.length; i++) {
            Client who = i % 2 == 0 ? rocca : colle;
            String opponent = i % 2 == 0 ? "Colle" : "Rocca";
            assertTrue(who.play(opponent, square(moves[i].substring(0, 2)), square(moves[i].substring(3)), (char) 0),
                    moves[i]);
            travel();
        }
    }

    private static int square(String s) {
        return (s.charAt(1) - '1') * 8 + (s.charAt(0) - 'a');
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
