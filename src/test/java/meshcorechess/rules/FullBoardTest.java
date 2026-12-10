package meshcorechess.rules;

import static meshcorechess.rules.Moves.legal;
import static meshcorechess.rules.Moves.play;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import meshcorechess.game.Board;
import meshcorechess.game.GameCodec;
import meshcorechess.game.GameMessage;

/** The position as the full-board message carries it, and a game resumed from one (docs/protocol.md §3.5, §7.6). */
class FullBoardTest {

    /** Boards of specs/codec/game-messages.md. */
    static Board tableBoard(String text) {
        return ((GameMessage.FullBoard) GameCodec.decode(text).orElseThrow()).board();
    }

    static final Board START = tableBoard("~FKqAAQjVjJBEREREAAAAAAAAAAAAAAAAAAAAAmZmZmcq966x4AAAb");
    static final Board AFTER_E4 = tableBoard("~FKqABQjVjJBERAREAAAAAAAAQAAAAAAAAAAAAmZmZmcq966z6gA3x");

    @Test
    void theStartPositionIsTheTablesBoard() {
        assertEquals(START, Rules.start().board());
    }

    @Test
    void afterADoublePushTheEnPassantFileIsSet() {
        Rules r = Rules.start();
        play(r, "e2e4");
        assertEquals(AFTER_E4, r.board());
        play(r, "g8f6");
        assertEquals(0, r.board().epFile(), "gone after the next move");
    }

    @Test
    void castlingRightsAndTheHalfMoveClockAreKept() {
        Rules r = Rules.start();
        play(r, "g1f3", "g8f6", "h1g1", "f6g8", "a2a3", "a7a6", "g1h1"); // white lost K side; 1 quiet ply since a7a6
        Board b = r.board();
        assertEquals(0b0111, b.castling(), "Q k q");
        assertEquals(1, b.halfmoveClock());
        assertTrue(b.blackToMove());
    }

    @Test
    void aGameResumedFromABoardGivesTheSameBoardBack() {
        Rules r = Rules.start();
        play(r, RulesTest.TABLE_GAME);
        Board b = r.board();
        assertEquals(b, Rules.from(b).board());
        assertEquals(START, Rules.from(START).board());
        assertEquals(AFTER_E4, Rules.from(AFTER_E4).board());
    }

    @Test
    void aGameResumedFromABoardFollowsTheRules() {
        Rules r = Rules.from(AFTER_E4);
        assertFalse(r.whiteToMove());
        assertFalse(legal(r, "e2e4"), "white has moved");
        play(r, "d7d5", "e4e5", "f7f5");
        assertTrue(legal(r, "e5f6"), "en passant");
    }

    @Test
    void resumedPositionsWithoutEnoughMaterialAreOver() {
        assertEquals(Ending.INSUFFICIENT_MATERIAL, Rules.from(board("4k3/8/8/8/8/8/8/4K3", false, 0, 0)).ending());
        assertEquals(Ending.INSUFFICIENT_MATERIAL, Rules.from(board("4k3/8/8/8/8/8/8/2B1K3", true, 0, 0)).ending());
        assertEquals(Ending.NONE, Rules.from(board("4k3/8/8/8/8/8/P7/4K3", false, 0, 0)).ending());
    }

    @Test
    void theFiftyMoveRuleCountsFromTheResumedClock() {
        Rules r = Rules.from(board("4k3/8/8/8/8/8/R7/4K3", false, 0, 99));
        assertEquals(Ending.NONE, r.ending());
        play(r, "a2b2");
        assertEquals(Ending.FIFTY_MOVES, r.ending());
    }

    /** A board from FEN piece placement, for positions the tests set up directly. */
    static Board board(String placement, boolean blackToMove, int castling, int halfmove) {
        String pieces = ".PNBRQK..pnbrqk";
        int[] sq = new int[64];
        String[] ranks = placement.split("/");
        for (int r = 0; r < 8; r++) {
            int file = 0;
            for (char ch : ranks[r].toCharArray()) {
                if (Character.isDigit(ch)) {
                    file += ch - '0';
                } else {
                    sq[(7 - r) * 8 + file++] = pieces.indexOf(ch);
                }
            }
        }
        return new Board(sq, blackToMove, castling, 0, halfmove);
    }
}
