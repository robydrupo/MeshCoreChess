package meshcorechess.game;

import java.util.Optional;

import meshcorechess.game.GameMessage.CloseReason;
import meshcorechess.game.GameMessage.Colour;
import meshcorechess.game.GameMessage.DrawAction;

/**
 * Writes and reads game message texts (docs/protocol.md §3). A text is a game message only if it matches a layout
 * exactly; anything else is chat. The codec checks the format, not the chess: legality and checksums are the
 * game's job.
 */
public final class GameCodec {

    static final char MARK = '~';
    /** Board digits in a full-board message: 276 bits (§3.5). */
    static final int BOARD_DIGITS = 46;

    private static final String REASONS = "dcvub"; // CloseReason order
    private static final String ACTIONS = "oad"; // DrawAction order
    private static final String PROMOTIONS = "qrbn";

    private GameCodec() {
    }

    public static String encode(GameMessage m) {
        StringBuilder s = new StringBuilder().append(MARK);
        if (m instanceof GameMessage.Invite i) {
            s.append(type('I', i.confirm())).append(game(i.game())).append(i.inviter() == Colour.WHITE ? 'w' : 'b')
                    .append(version(i.version()));
        } else if (m instanceof GameMessage.Accept a) {
            s.append(type('A', a.confirm())).append(game(a.game())).append(version(a.version()));
        } else if (m instanceof GameMessage.Close x) {
            s.append('X').append(game(x.game())).append(REASONS.charAt(x.reason().ordinal()));
        } else if (m instanceof GameMessage.Move v) {
            s.append(type('M', v.confirm())).append(game(v.game())).append(ply(v.ply()))
                    .append(Digits.one(v.from())).append(Digits.one(v.to()))
                    .append(v.promotion() == 0 ? '-' : promotion(v.promotion())).append(check(v.check()));
        } else if (m instanceof GameMessage.Draw d) {
            s.append(type('D', d.confirm())).append(game(d.game())).append(ply(d.ply()))
                    .append(ACTIONS.charAt(d.action().ordinal())).append(check(d.check()));
        } else if (m instanceof GameMessage.Resign r) {
            s.append(type('R', r.confirm())).append(game(r.game())).append(ply(r.ply())).append(check(r.check()));
        } else if (m instanceof GameMessage.Status k) {
            s.append('K').append(game(k.game())).append(ply(k.ply())).append(check(k.check()));
        } else if (m instanceof GameMessage.BoardRequest q) {
            s.append('Q').append(game(q.game())).append(ply(q.ply())).append(check(q.check()));
        } else if (m instanceof GameMessage.FullBoard f) {
            s.append('F').append(game(f.game())).append(ply(f.ply())).append(BoardDigits.encode(f.board()))
                    .append(check(f.check()));
        }
        return s.toString();
    }

    /** The game message in {@code text}, or empty if the text is chat. */
    public static Optional<GameMessage> decode(String t) {
        if (t.length() < 5 || t.charAt(0) != MARK || !Digits.all(t, 2, 4)) {
            return Optional.empty();
        }
        char type = t.charAt(1);
        boolean confirm = Character.isLowerCase(type);
        String game = t.substring(2, 4);
        GameMessage m = switch (Character.toUpperCase(type)) {
            case 'I' -> t.length() != 6 ? null : invite(t, game, confirm);
            case 'A' -> t.length() != 5 || Digits.valueOf(t.charAt(4)) < 0 ? null
                    : new GameMessage.Accept(game, Digits.valueOf(t.charAt(4)) + 1, confirm);
            case 'X' -> confirm || t.length() != 5 || REASONS.indexOf(t.charAt(4)) < 0 ? null
                    : new GameMessage.Close(game, CloseReason.values()[REASONS.indexOf(t.charAt(4))]);
            case 'M' -> t.length() != 11 ? null : move(t, game, confirm);
            case 'D' -> t.length() != 9 || !Digits.all(t, 4, 6) || !Digits.all(t, 7, 9)
                    || ACTIONS.indexOf(t.charAt(6)) < 0 ? null
                    : new GameMessage.Draw(game, Digits.valueOf(t, 4),
                            DrawAction.values()[ACTIONS.indexOf(t.charAt(6))], t.substring(7, 9), confirm);
            case 'R' -> t.length() != 8 || !Digits.all(t, 4, 8) ? null
                    : new GameMessage.Resign(game, Digits.valueOf(t, 4), t.substring(6, 8), confirm);
            case 'K' -> confirm || t.length() != 8 || !Digits.all(t, 4, 8) ? null
                    : new GameMessage.Status(game, Digits.valueOf(t, 4), t.substring(6, 8));
            case 'Q' -> confirm || t.length() != 8 || !Digits.all(t, 4, 8) ? null
                    : new GameMessage.BoardRequest(game, Digits.valueOf(t, 4), t.substring(6, 8));
            case 'F' -> confirm || t.length() != 6 + BOARD_DIGITS + 2 ? null : fullBoard(t, game);
            default -> null;
        };
        return Optional.ofNullable(m);
    }

    private static GameMessage invite(String t, String game, boolean confirm) {
        char col = t.charAt(4);
        int ver = Digits.valueOf(t.charAt(5));
        if ((col != 'w' && col != 'b') || ver < 0) {
            return null;
        }
        return new GameMessage.Invite(game, col == 'w' ? Colour.WHITE : Colour.BLACK, ver + 1, confirm);
    }

    private static GameMessage move(String t, String game, boolean confirm) {
        char pro = t.charAt(8);
        if (!Digits.all(t, 4, 8) || !Digits.all(t, 9, 11) || (pro != '-' && PROMOTIONS.indexOf(pro) < 0)) {
            return null;
        }
        return new GameMessage.Move(game, Digits.valueOf(t, 4), Digits.valueOf(t.charAt(6)),
                Digits.valueOf(t.charAt(7)), pro == '-' ? 0 : pro, t.substring(9, 11), confirm);
    }

    private static GameMessage fullBoard(String t, String game) {
        if (!Digits.all(t, 4, t.length())) {
            return null;
        }
        int ply = Digits.valueOf(t, 4);
        Board board = BoardDigits.decode(t.substring(6, 6 + BOARD_DIGITS));
        if (board == null || board.blackToMove() != (ply % 2 == 1)) {
            return null; // impossible board, or side to move not matching the ply (§3.5)
        }
        return new GameMessage.FullBoard(game, ply, board, t.substring(6 + BOARD_DIGITS));
    }

    private static char type(char upper, boolean confirm) {
        return confirm ? Character.toLowerCase(upper) : upper;
    }

    private static String game(String g) {
        return digits(g, "game");
    }

    private static String check(String c) {
        return digits(c, "check");
    }

    private static String digits(String s, String what) {
        if (s.length() != 2 || !Digits.all(s, 0, 2)) {
            throw new IllegalArgumentException(what + " must be 2 digits: " + s);
        }
        return s;
    }

    private static String ply(int ply) {
        return Digits.two(Math.floorMod(ply, 4096));
    }

    private static char version(int version) {
        return Digits.one(version - 1);
    }

    private static char promotion(char p) {
        if (PROMOTIONS.indexOf(p) < 0) {
            throw new IllegalArgumentException("not a promotion piece: " + p);
        }
        return p;
    }
}
