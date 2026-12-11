package meshcorechess.game;

import java.util.Arrays;

/**
 * A position as the full-board message carries it (docs/protocol.md §3.5). {@code squares}: 64 values a1…h8, 0 empty,
 * 1–6 white P N B R Q K, 9–14 black p n b r q k. {@code castling}: 4 bits K Q k q (K = 8). {@code epFile}: 0 none,
 * 1–8 = a–h. {@code halfmoveClock}: 0–255.
 */
public record Board(int[] squares, boolean blackToMove, int castling, int epFile, int halfmoveClock) {

    public Board {
        squares = squares.clone();
    }

    @Override
    public int[] squares() {
        return squares.clone();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Board b && Arrays.equals(squares, b.squares) && blackToMove == b.blackToMove
                && castling == b.castling && epFile == b.epFile && halfmoveClock == b.halfmoveClock;
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(squares) * 31 + Boolean.hashCode(blackToMove) + castling * 7 + epFile * 3
                + halfmoveClock;
    }
}
