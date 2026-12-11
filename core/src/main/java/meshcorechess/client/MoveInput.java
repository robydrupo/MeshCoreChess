package meshcorechess.client;

import meshcorechess.game.Board;
import meshcorechess.game.GameMessage.Colour;

/**
 * Moves made by tapping squares, 0 (a1) to 63 (h8), the same on every app's board (MES-23): tap one of your pieces
 * to pick it, then where it goes. Tapping the picked piece again puts it down; tapping another of yours picks that
 * one instead. A pawn reaching the last rank waits for the player's choice ({@link #promote}). One per screen.
 */
public final class MoveInput {

    private static final int NONE = -1;
    private static final int WHITE_PAWN = 1, BLACK_PAWN = 9;

    private final Client client;
    private int selected = NONE;
    private int promotionFrom = NONE;
    private int promotionTo = NONE;

    public MoveInput(Client client) {
        this.client = client;
    }

    /** The picked square, or -1. */
    public int selected() {
        return selected;
    }

    /** A pawn is waiting to promote: the screen asks which piece and calls {@link #promote}. */
    public boolean promotionPending() {
        return promotionFrom != NONE;
    }

    public void tap(String opponent, int square) {
        Board b = opponent == null ? null : client.position(opponent);
        if (b == null || client.result(opponent) != null) {
            selected = NONE;
            return;
        }
        boolean mine = isMine(opponent, b.squares()[square]);
        if (selected == NONE || selected == square) {
            selected = mine && selected == NONE ? square : NONE;
            return;
        }
        int from = selected;
        selected = NONE;
        int piece = b.squares()[from];
        if ((piece == WHITE_PAWN || piece == BLACK_PAWN) && (square / 8 == 7 || square / 8 == 0)) {
            promotionFrom = from;
            promotionTo = square;
            return;
        }
        if (!client.play(opponent, from, square, (char) 0) && mine) {
            selected = square; // not a legal move: pick this piece instead
        }
    }

    /** The player's choice for the waiting promotion: 'q', 'r', 'b' or 'n'; 0 cancels. */
    public void promote(String opponent, char piece) {
        if (!promotionPending()) {
            return;
        }
        int from = promotionFrom;
        int to = promotionTo;
        promotionFrom = NONE;
        promotionTo = NONE;
        if (piece != 0) {
            client.play(opponent, from, to, piece);
        }
    }

    private boolean isMine(String opponent, int piece) {
        GameView g = client.games().stream().filter(v -> v.opponent().equals(opponent)).findFirst().orElse(null);
        if (g == null || piece == 0) {
            return false;
        }
        return g.yourColour() == Colour.WHITE ? piece < 8 : piece > 8;
    }
}
