package meshcorechess.game;

/** Lets codec table tests read the 46 board digits of a row (BoardDigits is package-private). */
public final class BoardDigitsAccess {

    private BoardDigitsAccess() {
    }

    public static Board decode(String digits) {
        Board b = BoardDigits.decode(digits);
        if (b == null) {
            throw new IllegalArgumentException("not a board: " + digits);
        }
        return b;
    }
}
