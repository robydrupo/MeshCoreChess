package meshcorechess.client;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import meshcorechess.game.Digits;
import meshcorechess.game.GameCodec;
import meshcorechess.game.GameMessage;
import meshcorechess.game.GameMessage.Colour;
import meshcorechess.rules.Rules;

/**
 * One saved game as text a person can read (protocol §7.3, §11): "key: value" lines. About the opponent it holds
 * only the first 6 bytes of their key: no name, no full key, no path.
 */
final class SavedGame {

    static final int FORMAT = 1;
    private static final String NEVER = "never";
    private static final String NONE = "none";

    /** A game read back, with what was in flight and waiting when it was saved. */
    record Loaded(Games.Game game, String inFlightText, boolean inFlightMove, boolean inFlightStartsSilence,
            int inFlightAttempt, MoveState inFlightState, MoveState myLastState, List<Games.Pending> waiting) {
    }

    private SavedGame() {
    }

    /** The store name: the opponent's key prefix and the game ID's value (0-4095; IDs differ only in case). */
    static String name(Games.Game g) {
        int id = Digits.valueOf(g.game.charAt(0)) * 64 + Digits.valueOf(g.game.charAt(1));
        return HexFormat.of().formatHex(g.opponent.publicKey(), 0, 6) + "-" + String.format("%04d", id);
    }

    static String write(Games.Game g) {
        StringBuilder s = new StringBuilder();
        s.append("# MeshCore Chess saved game. The opponent is known only by the first 6 bytes of their key.\n");
        put(s, "format", "" + FORMAT);
        put(s, "game", g.game);
        put(s, "opponent key prefix", HexFormat.of().formatHex(g.opponent.publicKey(), 0, 6));
        put(s, "you play", colour(g.yours));
        put(s, "inviter plays", colour(g.inviter));
        put(s, "start", g.baseBoard == null ? "standard" : "ply " + g.base + ", " + Rules.fen(g.baseBoard));
        List<String> moves = new ArrayList<>();
        for (String m : g.moves) {
            String[] p = m.split(",");
            moves.add(Games.Game.text(Integer.parseInt(p[0]), Integer.parseInt(p[1]), (char) Integer.parseInt(p[2])));
        }
        put(s, "moves", moves.isEmpty() ? NONE : String.join(" ", moves));
        put(s, "chain hash", HexFormat.of().formatHex(g.chain.bytes()));
        put(s, "ended", ended(g));
        put(s, "draw offer", g.myOffer != null ? "yours at ply " + g.myOffer
                : g.theirOffer != null ? "theirs at ply " + g.theirOffer : NONE);
        put(s, "board differs", g.frozen ? "yes" : "no");
        put(s, "asked for board", g.askedForBoard ? "yes" : "no");
        put(s, "my last move", g.inFlightMove && g.inFlightText != null ? state(g.inFlight)
                : g.myLast == null ? NONE : state(g.myLast));
        put(s, "last sent", g.lastSent == null ? NONE : GameCodec.encode(g.lastSent));
        if (g.inFlightText != null) {
            put(s, "in flight", g.inFlightText);
            put(s, "in flight is", (g.inFlightStartsSilence ? "" : "nudge of ") + (g.inFlightMove ? "a move" : "a message"));
            put(s, "in flight state", state(g.inFlight));
            put(s, "in flight attempt", "" + (g.inFlight == null ? 0 : g.inFlight.attempt));
        }
        for (Games.Pending p : g.waiting) {
            put(s, "waiting", (p.move() ? "move " : p.request() ? "request " : "message ") + GameCodec.encode(p.message()));
        }
        put(s, "delivered at", time(g.deliveredAt));
        put(s, "last heard", time(g.lastHeard));
        put(s, "last nudge", g.lastNudge == null ? NEVER : time(g.lastNudge));
        return s.toString();
    }

    /** The saved game, or null if the text is not one this version reads. */
    static Loaded read(String text, List<Contact> contacts, String selfName) {
        Map<String, String> v = new LinkedHashMap<>();
        List<String> waitingLines = new ArrayList<>();
        for (String line : text.split("\n")) {
            int colon = line.indexOf(": ");
            if (line.startsWith("#") || colon < 0) {
                continue;
            }
            String key = line.substring(0, colon);
            String value = line.substring(colon + 2).trim();
            if (key.equals("waiting")) {
                waitingLines.add(value);
            } else {
                v.put(key, value);
            }
        }
        if (!("" + FORMAT).equals(v.get("format"))) {
            return null;
        }
        byte[] prefix = HexFormat.of().parseHex(v.get("opponent key prefix"));
        Contact opponent = contacts.stream()
                .filter(c -> java.util.Arrays.equals(c.publicKey(), 0, 6, prefix, 0, 6)).findFirst()
                .orElse(new Contact(v.get("opponent key prefix"), prefix)); // not on the radio: known by prefix
        Games.Game g = new Games.Game(opponent, v.get("game"), colourOf(v.get("you play")),
                colourOf(v.get("inviter plays")));
        String start = v.get("start");
        if (!start.equals("standard")) {
            int comma = start.indexOf(", ");
            g.reset(Integer.parseInt(start.substring(4, comma)), Rules.board(start.substring(comma + 2)));
        }
        if (!v.get("moves").equals(NONE)) {
            for (String m : v.get("moves").split(" ")) {
                int from = square(m, 0);
                int to = square(m, 3);
                char pro = m.length() > 6 ? m.charAt(6) : 0;
                g.apply(from, to, pro);
            }
        }
        if (!HexFormat.of().formatHex(g.chain.bytes()).equals(v.get("chain hash"))) {
            g.frozen = true; // the file does not match itself: treat it as boards that differ (§7.6)
        }
        readEnded(g, v.get("ended"), selfName);
        String offer = v.get("draw offer");
        if (offer.startsWith("yours at ply ")) {
            g.myOffer = Integer.parseInt(offer.substring(13));
        } else if (offer.startsWith("theirs at ply ")) {
            g.theirOffer = Integer.parseInt(offer.substring(14));
        }
        g.frozen |= v.get("board differs").equals("yes");
        g.askedForBoard = v.get("asked for board").equals("yes");
        g.lastSent = v.get("last sent").equals(NONE) ? null : GameCodec.decode(v.get("last sent")).orElse(null);
        g.deliveredAt = timeOf(v.get("delivered at"));
        g.lastHeard = timeOf(v.get("last heard"));
        g.lastNudge = v.get("last nudge").equals(NEVER) ? null : timeOf(v.get("last nudge"));
        List<Games.Pending> waiting = new ArrayList<>();
        for (String w : waitingLines) {
            int space = w.indexOf(' ');
            String kind = w.substring(0, space);
            GameCodec.decode(w.substring(space + 1)).ifPresent(m ->
                    waiting.add(new Games.Pending(m, kind.equals("move"), kind.equals("request"))));
        }
        MoveState myLast = v.get("my last move").equals(NONE) ? null : stateOf(v.get("my last move"));
        String inFlight = v.get("in flight");
        String is = v.getOrDefault("in flight is", "a message");
        return new Loaded(g, inFlight, is.endsWith("a move"), !is.startsWith("nudge"),
                inFlight == null ? 0 : Integer.parseInt(v.get("in flight attempt")),
                inFlight == null ? null : stateOf(v.get("in flight state")), myLast, waiting);
    }

    private static String ended(Games.Game g) {
        if (g.result == null) {
            return "no";
        }
        if (g.result.equals(Games.DRAW_BY_AGREEMENT)) {
            return "draw agreed at ply " + g.endPly;
        }
        if (g.result.endsWith(" wins by resignation")) {
            boolean iLost = g.result.equals(g.opponent.name() + " wins by resignation");
            return (iLost ? "you" : "opponent") + " resigned at ply " + g.endPly;
        }
        return "by the rules"; // found again by replaying the moves
    }

    private static void readEnded(Games.Game g, String ended, String selfName) {
        if (ended.startsWith("draw agreed at ply ")) {
            g.result = Games.DRAW_BY_AGREEMENT;
            g.endPly = Integer.parseInt(ended.substring(19));
        } else if (ended.startsWith("you resigned at ply ")) {
            g.result = g.opponent.name() + " wins by resignation";
            g.endPly = Integer.parseInt(ended.substring(20));
        } else if (ended.startsWith("opponent resigned at ply ")) {
            g.result = selfName + " wins by resignation";
            g.endPly = Integer.parseInt(ended.substring(25));
        }
    }

    private static void put(StringBuilder s, String key, String value) {
        s.append(key).append(": ").append(value).append('\n');
    }

    private static String colour(Colour c) {
        return c == Colour.WHITE ? "white" : "black";
    }

    private static Colour colourOf(String s) {
        return s.equals("white") ? Colour.WHITE : Colour.BLACK;
    }

    private static String state(Delivery d) {
        return (d == null ? MoveState.SENDING : d.state()).label().toLowerCase(java.util.Locale.ROOT);
    }

    private static MoveState stateOf(String s) {
        for (MoveState m : MoveState.values()) {
            if (m.label().equalsIgnoreCase(s)) {
                return m;
            }
        }
        return MoveState.SENDING;
    }

    private static String time(long millis) {
        return millis == 0 ? NEVER : Instant.ofEpochMilli(millis).toString();
    }

    private static long timeOf(String s) {
        return s.equals(NEVER) ? 0 : Instant.parse(s).toEpochMilli();
    }

    private static int square(String m, int at) {
        return (m.charAt(at + 1) - '1') * 8 + (m.charAt(at) - 'a');
    }
}
