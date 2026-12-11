package meshcorechess.rules;

import static meshcorechess.rules.Moves.legal;
import static meshcorechess.rules.Moves.play;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Legal moves, castling (the king's move), en passant and promotion (docs/protocol.md §3.3, §6). */
class RulesTest {

    /** The game of specs/codec/chain-hash.md, as from-to moves. */
    static final String[] TABLE_GAME = {"e2e4", "g8f6", "e4e5", "d7d5", "e5d6", "g7g6", "g1f3", "f8g7", "f1e2",
        "e8g8", "d6c7", "b8c6", "c7d8q", "f8d8", "e1g1"};

    @Test
    void theChainHashTableGameIsLegal() {
        Rules r = Rules.start();
        play(r, TABLE_GAME);
        assertTrue(r.whiteToMove() == false, "black to move after 15 plies");
        assertEquals(Ending.NONE, r.ending());
    }

    @Test
    void movingOutOfTurnIsIllegal() {
        Rules r = Rules.start();
        assertFalse(legal(r, "e7e5"));
        assertThrows(IllegalMoveException.class, () -> play(r, "e7e5"));
        assertTrue(r.whiteToMove(), "nothing changed");
    }

    @Test
    void impossibleMovesAreIllegal() {
        Rules r = Rules.start();
        assertFalse(legal(r, "e2e5"));
        assertFalse(legal(r, "e2e2"));
        assertFalse(legal(r, "e1g1"), "castling through pieces");
        assertFalse(legal(r, "a1a1"));
    }

    @Test
    void enPassantOnlyRightAfterTheDoublePush() {
        Rules r = Rules.start();
        play(r, "e2e4", "a7a6", "e4e5", "d7d5");
        assertTrue(legal(r, "e5d6"));
        play(r, "h2h3", "h7h6");
        assertFalse(legal(r, "e5d6"), "too late");
    }

    @Test
    void promotionNeedsAPieceAndOnlyOnTheLastRank() {
        Rules r = Rules.start();
        play(r, "e2e4", "d7d5", "e4d5", "g8f6", "d5d6", "b8c6", "d6c7", "a7a6");
        assertFalse(legal(r, "c7d8"), "no piece named");
        assertFalse(legal(r, "c7d8k"), "not a promotion piece");
        assertTrue(legal(r, "c7d8n"));
        assertTrue(legal(r, "c7d8q"));
        assertFalse(legal(r, "g2g3q"), "not the last rank");
    }

    @Test
    void castlingIsTheKingsMoveAndNeedsTheRights() {
        Rules r = Rules.start();
        play(r, "e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6");
        assertTrue(legal(r, "e1g1"));
        play(r, "h1g1", "f8c5", "g1h1", "d7d6");
        assertFalse(legal(r, "e1g1"), "the rook has moved");
    }
}
