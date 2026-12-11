package meshcorechess.steps;

import java.util.List;

import meshcorechess.rules.Rules;

/** Counts promotions, castlings and en passant captures in a move list, replaying it with the rules. */
record Specials(int promotions, int castlings, int enPassants) {

    boolean allPresent() {
        return promotions > 0 && castlings > 0 && enPassants > 0;
    }

    static Specials count(List<String> moves) {
        Rules r = Rules.start();
        int pro = 0;
        int castle = 0;
        int ep = 0;
        for (String m : moves) {
            int from = PlaySteps.square(m.substring(0, 2));
            int to = PlaySteps.square(m.substring(2, 4));
            char p = m.length() > 4 ? m.charAt(4) : 0;
            int[] sq = r.board().squares();
            int piece = sq[from] & 7; // 1 pawn … 6 king, either colour (protocol §3.5 values)
            if (p != 0) {
                pro++;
            }
            if (piece == 6 && Math.abs(from % 8 - to % 8) == 2) {
                castle++;
            }
            if (piece == 1 && from % 8 != to % 8 && sq[to] == 0) {
                ep++;
            }
            r.play(from, to, p);
        }
        return new Specials(pro, castle, ep);
    }
}
