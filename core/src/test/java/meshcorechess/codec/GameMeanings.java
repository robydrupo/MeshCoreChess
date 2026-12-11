package meshcorechess.codec;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import meshcorechess.game.Board;
import meshcorechess.game.GameMessage;
import meshcorechess.game.GameMessage.CloseReason;
import meshcorechess.game.GameMessage.Colour;
import meshcorechess.game.GameMessage.DrawAction;

/**
 * Test adapter between game messages and the meaning vocabulary of {@code specs/codec/game-messages.md}. Only this
 * class knows both.
 */
final class GameMeanings {

    private static final String PIECES = ".PNBRQK..pnbrqk";

    private GameMeanings() {
    }

    static String of(GameMessage m) {
        String c = confirm(m);
        if (m instanceof GameMessage.Invite i) {
            return join("invite", "game=" + i.game(), "inviter=" + lower(i.inviter()), "version=" + i.version()) + c;
        }
        if (m instanceof GameMessage.Accept a) {
            return join("accept", "game=" + a.game(), "version=" + a.version()) + c;
        }
        if (m instanceof GameMessage.Close x) {
            return join("close", "game=" + x.game(), "reason=" + lower(x.reason()));
        }
        if (m instanceof GameMessage.Move v) {
            String pro = v.promotion() == 0 ? "" : "  promotion=" + v.promotion();
            return join("move", "game=" + v.game(), "ply=" + v.ply(), "from=" + square(v.from()),
                    "to=" + square(v.to())) + pro + "  check=" + v.check() + c;
        }
        if (m instanceof GameMessage.Draw d) {
            return join("draw", "game=" + d.game(), "ply=" + d.ply(), "action=" + lower(d.action()),
                    "check=" + d.check()) + c;
        }
        if (m instanceof GameMessage.Resign r) {
            return join("resign", "game=" + r.game(), "ply=" + r.ply(), "check=" + r.check()) + c;
        }
        if (m instanceof GameMessage.Status s) {
            return join("status", "game=" + s.game(), "ply=" + s.ply(), "check=" + s.check());
        }
        if (m instanceof GameMessage.BoardRequest q) {
            return join("board_request", "game=" + q.game(), "ply=" + q.ply(), "check=" + q.check());
        }
        if (m instanceof GameMessage.FullBoard f) {
            return join("full_board", "game=" + f.game(), "ply=" + f.ply(), "position=\"" + fen(f.board()) + "\"",
                    "check=" + f.check());
        }
        throw new IllegalArgumentException("no meaning for " + m);
    }

    /** The message described by a meaning (not "chat"). */
    static GameMessage parse(String meaning) {
        String[] parts = meaning.split(" {2,}");
        String name = parts[0];
        Map<String, String> f = new LinkedHashMap<>();
        for (int i = 1; i < parts.length; i++) {
            int eq = parts[i].indexOf('=');
            f.put(eq < 0 ? parts[i] : parts[i].substring(0, eq),
                    eq < 0 ? "" : parts[i].substring(eq + 1).replace("\"", ""));
        }
        boolean confirm = f.containsKey("confirm");
        String game = f.get("game");
        return switch (name) {
            case "invite" -> new GameMessage.Invite(game, Colour.valueOf(upper(f.get("inviter"))),
                    Integer.parseInt(f.get("version")), confirm);
            case "accept" -> new GameMessage.Accept(game, Integer.parseInt(f.get("version")), confirm);
            case "close" -> new GameMessage.Close(game, CloseReason.valueOf(upper(f.get("reason"))));
            case "move" -> new GameMessage.Move(game, ply(f), square(f.get("from")), square(f.get("to")),
                    f.containsKey("promotion") ? f.get("promotion").charAt(0) : 0, f.get("check"), confirm);
            case "draw" -> new GameMessage.Draw(game, ply(f), DrawAction.valueOf(upper(f.get("action"))),
                    f.get("check"), confirm);
            case "resign" -> new GameMessage.Resign(game, ply(f), f.get("check"), confirm);
            case "status" -> new GameMessage.Status(game, ply(f), f.get("check"));
            case "board_request" -> new GameMessage.BoardRequest(game, ply(f), f.get("check"));
            case "full_board" -> new GameMessage.FullBoard(game, ply(f), board(f.get("position")), f.get("check"));
            default -> throw new IllegalArgumentException("unknown message " + name);
        };
    }

    /** FEN without the move number; the en passant square is derived from the file and the side to move. */
    static String fen(Board b) {
        int[] sq = b.squares();
        StringBuilder s = new StringBuilder();
        for (int rank = 7; rank >= 0; rank--) {
            int empty = 0;
            for (int file = 0; file < 8; file++) {
                int v = sq[rank * 8 + file];
                if (v == 0) {
                    empty++;
                    continue;
                }
                if (empty > 0) {
                    s.append(empty);
                    empty = 0;
                }
                s.append(PIECES.charAt(v));
            }
            if (empty > 0) {
                s.append(empty);
            }
            if (rank > 0) {
                s.append('/');
            }
        }
        StringBuilder castling = new StringBuilder();
        String flags = "KQkq";
        for (int i = 0; i < 4; i++) {
            if ((b.castling() & (8 >> i)) != 0) {
                castling.append(flags.charAt(i));
            }
        }
        String ep = b.epFile() == 0 ? "-" : "" + "abcdefgh".charAt(b.epFile() - 1) + (b.blackToMove() ? "3" : "6");
        return s + " " + (b.blackToMove() ? "b" : "w") + " " + (castling.isEmpty() ? "-" : castling) + " " + ep
                + " " + b.halfmoveClock();
    }

    static Board board(String fen) {
        String[] p = fen.split(" ");
        int[] sq = new int[64];
        String[] ranks = p[0].split("/");
        for (int r = 0; r < 8; r++) {
            int file = 0;
            for (char ch : ranks[r].toCharArray()) {
                if (Character.isDigit(ch)) {
                    file += ch - '0';
                } else {
                    sq[(7 - r) * 8 + file++] = PIECES.indexOf(ch);
                }
            }
        }
        int castling = 0;
        for (int i = 0; i < 4; i++) {
            if (p[2].indexOf("KQkq".charAt(i)) >= 0) {
                castling |= 8 >> i;
            }
        }
        int ep = p[3].equals("-") ? 0 : p[3].charAt(0) - 'a' + 1;
        return new Board(sq, p[1].equals("b"), castling, ep, Integer.parseInt(p[4]));
    }

    private static int ply(Map<String, String> f) {
        return Integer.parseInt(f.get("ply"));
    }

    private static String square(int i) {
        return "" + "abcdefgh".charAt(i % 8) + (i / 8 + 1);
    }

    private static int square(String s) {
        return (s.charAt(0) - 'a') + 8 * (s.charAt(1) - '1');
    }

    private static String confirm(GameMessage m) {
        boolean c = m instanceof GameMessage.Invite i && i.confirm()
                || m instanceof GameMessage.Accept a && a.confirm()
                || m instanceof GameMessage.Move v && v.confirm()
                || m instanceof GameMessage.Draw d && d.confirm()
                || m instanceof GameMessage.Resign r && r.confirm();
        return c ? "  confirm" : "";
    }

    private static String lower(Enum<?> e) {
        return e.name().toLowerCase(Locale.ROOT);
    }

    private static String upper(String s) {
        return s.toUpperCase(Locale.ROOT);
    }

    private static String join(String name, String... fields) {
        return name + "  " + String.join("  ", List.of(fields));
    }
}
