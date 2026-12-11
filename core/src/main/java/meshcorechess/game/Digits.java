package meshcorechess.game;

/** The base64url digits of game messages (docs/protocol.md §3.1): A–Z a–z 0–9 - _ = 0–63, most significant first. */
public final class Digits {

    static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

    private Digits() {
    }

    /** One digit, 0–63. */
    public static char one(int value) {
        if (value < 0 || value > 63) {
            throw new IllegalArgumentException("not a 1-digit value: " + value);
        }
        return ALPHABET.charAt(value);
    }

    /** Two digits, 0–4095. */
    public static String two(int value) {
        if (value < 0 || value > 4095) {
            throw new IllegalArgumentException("not a 2-digit value: " + value);
        }
        return "" + ALPHABET.charAt(value >> 6) + ALPHABET.charAt(value & 63);
    }

    /** The value of one digit, or -1 if {@code c} is not a digit. */
    public static int valueOf(char c) {
        return ALPHABET.indexOf(c);
    }

    /** The value of the two digits at {@code at}, or -1 if either is not a digit. */
    public static int valueOf(String s, int at) {
        int hi = valueOf(s.charAt(at));
        int lo = valueOf(s.charAt(at + 1));
        return hi < 0 || lo < 0 ? -1 : (hi << 6) | lo;
    }

    /** Whether every character of {@code s} from {@code from} (inclusive) to {@code to} (exclusive) is a digit. */
    static boolean all(String s, int from, int to) {
        for (int i = from; i < to; i++) {
            if (valueOf(s.charAt(i)) < 0) {
                return false;
            }
        }
        return true;
    }
}
