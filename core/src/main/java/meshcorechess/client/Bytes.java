package meshcorechess.client;

/**
 * Hex and byte-range helpers. They answer as java.util.HexFormat, Arrays.equals and Arrays.compareUnsigned (Java
 * 9-17) do, which Android 8, the oldest Android the app supports, does not have (MES-22).
 */
final class Bytes {

    private static final char[] DIGITS = "0123456789abcdef".toCharArray();

    private Bytes() {
    }

    /** Lower-case hex, two digits a byte. */
    static String hex(byte[] b) {
        return hex(b, 0, b.length);
    }

    /** Lower-case hex of bytes {@code from} (inclusive) to {@code to} (exclusive). */
    static String hex(byte[] b, int from, int to) {
        StringBuilder s = new StringBuilder(2 * (to - from));
        for (int i = from; i < to; i++) {
            s.append(DIGITS[(b[i] >> 4) & 0xf]).append(DIGITS[b[i] & 0xf]);
        }
        return s.toString();
    }

    /** The bytes of a hex string, upper or lower case; anything else is an IllegalArgumentException. */
    static byte[] parseHex(CharSequence s) {
        if (s.length() % 2 != 0) {
            throw new IllegalArgumentException("odd number of hex digits");
        }
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) {
            b[i] = (byte) (digit(s.charAt(2 * i)) << 4 | digit(s.charAt(2 * i + 1)));
        }
        return b;
    }

    private static int digit(char c) {
        int d = Character.digit(c, 16);
        if (d < 0 || c > 'f') { // Character.digit also takes non-ASCII digits
            throw new IllegalArgumentException("not a hex digit: " + c);
        }
        return d;
    }

    /** Whether the two ranges hold the same bytes (and so have the same length). */
    static boolean equal(byte[] a, int aFrom, int aTo, byte[] b, int bFrom, int bTo) {
        check(a, aFrom, aTo);
        check(b, bFrom, bTo);
        if (aTo - aFrom != bTo - bFrom) {
            return false;
        }
        for (int i = 0; i < aTo - aFrom; i++) {
            if (a[aFrom + i] != b[bFrom + i]) {
                return false;
            }
        }
        return true;
    }

    /** Compares as unsigned bytes (0-255): the first difference decides, then the shorter comes first. */
    static int compareUnsigned(byte[] a, byte[] b) {
        return compareUnsigned(a, 0, a.length, b, 0, b.length);
    }

    /** As {@link #compareUnsigned(byte[], byte[])}, on two ranges. */
    static int compareUnsigned(byte[] a, int aFrom, int aTo, byte[] b, int bFrom, int bTo) {
        check(a, aFrom, aTo);
        check(b, bFrom, bTo);
        int n = Math.min(aTo - aFrom, bTo - bFrom);
        for (int i = 0; i < n; i++) {
            int d = (a[aFrom + i] & 0xff) - (b[bFrom + i] & 0xff);
            if (d != 0) {
                return d;
            }
        }
        return (aTo - aFrom) - (bTo - bFrom);
    }

    private static void check(byte[] b, int from, int to) {
        if (from > to) {
            throw new IllegalArgumentException("from " + from + " > to " + to);
        }
        if (from < 0 || to > b.length) {
            throw new ArrayIndexOutOfBoundsException("range " + from + "-" + to + " of " + b.length);
        }
    }
}
