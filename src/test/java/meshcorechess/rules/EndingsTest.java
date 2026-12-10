package meshcorechess.rules;

import static meshcorechess.rules.Moves.play;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Endings both clients detect by themselves, with no message (docs/protocol.md §6). */
class EndingsTest {

    @Test
    void foolsMateIsCheckmate() {
        Rules r = Rules.start();
        play(r, "f2f3", "e7e5", "g2g4");
        assertEquals(Ending.NONE, r.ending());
        play(r, "d8h4");
        assertEquals(Ending.CHECKMATE, r.ending());
    }

    @Test
    void aTenMoveStalemate() {
        Rules r = Rules.start();
        play(r, "e2e3", "a7a5", "d1h5", "a8a6", "h5a5", "h7h5", "h2h4", "a6h6", "a5c7", "f7f6", "c7d7", "e8f7",
                "d7b7", "d8d3", "b7b8", "d3h7", "b8c8", "f7g6");
        assertEquals(Ending.NONE, r.ending());
        play(r, "c8e6");
        assertEquals(Ending.STALEMATE, r.ending());
    }

    @Test
    void thirdRepetitionEndsTheGame() {
        Rules r = Rules.start();
        play(r, "g1f3", "g8f6", "f3g1", "f6g8"); // start position, second time
        assertEquals(Ending.NONE, r.ending());
        play(r, "g1f3", "g8f6", "f3g1", "f6g8"); // third time
        assertEquals(Ending.THREEFOLD_REPETITION, r.ending());
    }
}
