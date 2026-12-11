package meshcorechess.game;

/**
 * The 46-digit board of a full-board message (docs/protocol.md §3.5): 64 squares × 4 bits (a1 first), side to move
 * 1 bit, castling 4 bits (K Q k q), en passant file 4 bits, half-move clock 8 bits, 3 zero bits; most significant
 * bit first, 6 bits per digit.
 */
final class BoardDigits {

    private static final int BITS = 276;

    private BoardDigits() {
    }

    static String encode(Board b) {
        Bits w = new Bits();
        for (int v : b.squares()) {
            if (!isPiece(v)) {
                throw new IllegalArgumentException("not a square value: " + v);
            }
            w.put(v, 4);
        }
        w.put(b.blackToMove() ? 1 : 0, 1);
        w.put(b.castling(), 4);
        w.put(b.epFile(), 4);
        w.put(b.halfmoveClock(), 8);
        w.put(0, 3);
        return w.digits();
    }

    /** The board, or null if the digits do not describe one. */
    static Board decode(String digits) {
        Bits r = Bits.of(digits);
        int[] squares = new int[64];
        for (int i = 0; i < 64; i++) {
            squares[i] = r.take(4);
            if (!isPiece(squares[i])) {
                return null;
            }
        }
        boolean black = r.take(1) == 1;
        int castling = r.take(4);
        int ep = r.take(4);
        int halfmove = r.take(8);
        if (ep > 8 || r.take(3) != 0) {
            return null;
        }
        return new Board(squares, black, castling, ep, halfmove);
    }

    private static boolean isPiece(int v) {
        return (v >= 0 && v <= 6) || (v >= 9 && v <= 14);
    }

    /** A bit string read and written most significant bit first. */
    private static final class Bits {
        private final StringBuilder bits = new StringBuilder();
        private int at;

        static Bits of(String digits) {
            Bits b = new Bits();
            for (char c : digits.toCharArray()) {
                b.put(Digits.valueOf(c), 6);
            }
            return b;
        }

        void put(int value, int width) {
            if (value < 0 || value >= (1 << width)) {
                throw new IllegalArgumentException(value + " does not fit in " + width + " bits");
            }
            for (int i = width - 1; i >= 0; i--) {
                bits.append((value >> i) & 1);
            }
        }

        int take(int width) {
            int v = Integer.parseInt(bits.substring(at, at + width), 2);
            at += width;
            return v;
        }

        String digits() {
            if (bits.length() != BITS) {
                throw new IllegalStateException(bits.length() + " bits");
            }
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < BITS; i += 6) {
                s.append(Digits.one(Integer.parseInt(bits.substring(i, i + 6), 2)));
            }
            return s.toString();
        }
    }
}
