package meshcorechess.rules;

/** Test helper: plays moves written as "e2e4" or "c7d8q". */
final class Moves {

    private Moves() {
    }

    static int sq(String s) {
        return (s.charAt(0) - 'a') + 8 * (s.charAt(1) - '1');
    }

    static char pro(String m) {
        return m.length() > 4 ? m.charAt(4) : 0;
    }

    static void play(Rules r, String... moves) {
        for (String m : moves) {
            r.play(sq(m.substring(0, 2)), sq(m.substring(2, 4)), pro(m));
        }
    }

    static boolean legal(Rules r, String m) {
        return r.isLegal(sq(m.substring(0, 2)), sq(m.substring(2, 4)), pro(m));
    }
}
