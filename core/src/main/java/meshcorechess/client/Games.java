package meshcorechess.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;

import meshcorechess.game.ChainHash;
import meshcorechess.game.Digits;
import meshcorechess.game.GameCodec;
import meshcorechess.game.GameMessage;
import meshcorechess.game.GameMessage.Colour;
import meshcorechess.rules.Ending;
import meshcorechess.rules.Rules;
import meshcorechess.time.Scheduler;

/** The player's invites and games, driven by game messages (docs/protocol.md §6, §8). Runs on the scheduler. */
final class Games {

    /** The protocol version this client speaks (§3.3: {@code A} = 1). */
    static final int PROTOCOL_VERSION = 1;

    /** Invite expiry, protocol §10. */
    static final long INVITE_EXPIRY_MILLIS = 24 * 3_600_000L;

    /** Sends a text to a contact; the returned delivery follows it. */
    interface Out {
        Delivery send(Contact to, String text);

        /**
         * A message saved before a restart (§7.3): if it was still being sent, it goes again from {@code attempt}
         * with a fresh timestamp; otherwise it is only followed again, in {@code state}.
         */
        Delivery restore(Contact to, String text, int attempt, MoveState state);
    }

    /** A game message waiting for the one in flight (§7.1); a request (Q) does not count as the last message sent. */
    record Pending(GameMessage message, boolean move, boolean request) {
    }

    private record Outgoing(Contact to, String game, Colour colour) {
    }

    private record Incoming(Contact from, String game, Colour inviter) {
    }

    /** A running game. {@code moves} holds "from,to,pro" per ply from {@code base}. */
    static final class Game {
        final Contact opponent;
        final String game;
        final Colour yours;
        final Colour inviter;
        Rules rules = Rules.start();
        final List<String> moves = new ArrayList<>();
        ChainHash chain;
        int ply;
        String lastMove;
        Delivery myLast;
        /** How the game ended, or null while it goes on. */
        String result;
        /** The ply at which a resignation or a draw by agreement ended the game, or null. */
        Integer endPly;
        /** A move that lost a crossing (§6.2): shown, not counted. */
        String notCounted;
        /** The ply and board the history starts from: 0 and the start, or the last full board (§7.6). */
        int base;
        meshcorechess.game.Board baseBoard;
        /** I asked for the opponent's board (§7.6); the full board I sent in answer, or null. */
        boolean askedForBoard;
        GameMessage.FullBoard sentBoard;
        /** The chain after each ply from {@code base}, index 0 = at {@code base}. */
        final List<ChainHash> chains = new ArrayList<>();
        /** The game message I sent last (§7.1: one in flight per game), and the ones waiting for it. */
        Delivery inFlight;
        final java.util.ArrayDeque<Pending> waiting = new java.util.ArrayDeque<>();
        /** The text in flight (also before the radio has it: write-ahead, §7.3), and what it is. */
        String inFlightText;
        boolean inFlightMove;
        boolean inFlightStartsSilence;
        /** The text last written to the store. */
        String savedText;
        /** The boards differ (§7.6): no moves, draw offers or nudges until a full board arrives. */
        boolean frozen;
        /** The game message I sent last (upper case), for a nudge or an answer to one. */
        GameMessage lastSent;
        /** When my last message became delivered, and when the opponent was last heard (the silence clock). */
        long deliveredAt;
        long lastHeard;
        Long lastNudge;
        /** Nudges answered, by text, and when (§7.4: once per 60 s). */
        final java.util.Map<String, Long> answered = new java.util.HashMap<>();
        /** The ply at which I resigned, or null. */
        Integer iResignedAt;
        /** The ply of my draw offer, or null. */
        Integer myOffer;
        /** The ply of the opponent's open draw offer, or null. */
        Integer theirOffer;
        /** What the log was last told about the game's end and its frozen board (MES-19). */
        String loggedResult;
        boolean loggedFrozen;

        Game(Contact opponent, String game, Colour yours, Colour inviter) {
            this.opponent = opponent;
            this.game = game;
            this.yours = yours;
            this.inviter = inviter;
            this.chain = ChainHash.start(game, inviter);
            chains.add(chain);
        }

        /** Whether the move at {@code ply} is mine (White plays the odd plies). */
        boolean mine(int ply) {
            return (ply % 2 == 1) == (yours == Colour.WHITE);
        }

        /** §6.2: takes back the last move, which lost a crossing; it stays visible as not counted. */
        void takeBack() {
            notCounted = lastMove;
            moves.remove(moves.size() - 1);
            chains.remove(chains.size() - 1);
            ply--;
            chain = chains.get(ply - base);
            rules = baseBoard == null ? Rules.start() : Rules.from(baseBoard);
            lastMove = null;
            for (String m : moves) {
                String[] p = m.split(",");
                int from = Integer.parseInt(p[0]);
                int to = Integer.parseInt(p[1]);
                char pro = (char) Integer.parseInt(p[2]);
                rules.play(from, to, pro);
                lastMove = text(from, to, pro);
            }
        }

        static String text(int from, int to, char promotion) {
            return square(from) + "-" + square(to) + (promotion == 0 ? "" : "=" + promotion);
        }

        boolean yourTurn() {
            return rules.whiteToMove() == (yours == Colour.WHITE);
        }

        /** §3.5, §7.6: the game goes on from this board; the history before it is gone (repetitions too). */
        void reset(int newPly, meshcorechess.game.Board board) {
            base = newPly;
            baseBoard = board;
            ply = newPly;
            rules = Rules.from(board);
            chain = ChainHash.fullBoard(game, newPly, board);
            chains.clear();
            chains.add(chain);
            moves.clear();
            lastMove = null;
            notCounted = null;
            lastSent = null;
            myOffer = null;
            theirOffer = null;
            frozen = false;
            askedForBoard = false;
            result = result(rules.ending(), rules.whiteToMove());
        }

        /** Applies a legal move: rules, checksum, ply, history. */
        void apply(int from, int to, char promotion) {
            rules.play(from, to, promotion);
            chain = chain.then(from, to, promotion);
            ply++;
            moves.add(from + "," + to + "," + (int) promotion);
            chains.add(chain);
            lastMove = text(from, to, promotion);
            theirOffer = null; // an offer lapses at the next move (owner's choice, MES-11)
            result = result(rules.ending(), rules.whiteToMove());
        }

        /** §8.3: both clients see the same ending from the same moves; nothing more is sent. */
        private static String result(Ending e, boolean whiteToMove) {
            return switch (e) {
                case CHECKMATE -> "Checkmate, " + (whiteToMove ? "Black" : "White") + " wins";
                case STALEMATE -> "Draw by stalemate";
                case INSUFFICIENT_MATERIAL -> "Draw by insufficient material";
                case FIFTY_MOVES -> "Draw by the 50-move rule";
                case THREEFOLD_REPETITION -> "Draw by threefold repetition";
                case NONE -> null;
            };
        }
    }

    private final Out out;
    private final Random random;
    private final Scheduler scheduler;
    private final List<Outgoing> outgoing = new ArrayList<>();
    private final List<Incoming> incoming = new ArrayList<>();
    private final List<Game> games = new ArrayList<>();
    private final List<String> notices = new ArrayList<>();
    /** The player's own radio key (SELF_INFO), for the crossed-invites rule. */
    private byte[] selfKey = new byte[0];
    /** The player's own radio name (SELF_INFO), for results such as "Colle wins by resignation". */
    private String selfName = "";

    private final meshcorechess.store.GameStore store;

    Games(Out out, Random random, Scheduler scheduler) {
        this(out, random, scheduler, meshcorechess.store.GameStore.none());
    }

    Games(Out out, Random random, Scheduler scheduler, meshcorechess.store.GameStore store) {
        this.out = out;
        this.random = random;
        this.scheduler = scheduler;
        this.store = store;
    }

    /** Where game events go: the client's log (MES-19). */
    private java.util.function.Consumer<String> events = e -> {
    };

    void onEvent(java.util.function.Consumer<String> events) {
        this.events = events;
    }

    /** Writes every game whose saved text changed (§7.3, §11), and tells the log how games ended or froze. */
    void saveChanged() {
        for (Game g : games) {
            save(g);
            logChanges(g);
        }
    }

    private void logChanges(Game g) {
        if (g.result != null && !g.result.equals(g.loggedResult)) {
            g.loggedResult = g.result;
            events.accept("game " + g.game + " over at ply " + g.ply + ": " + anonymous(g, g.result));
        }
        if (g.frozen != g.loggedFrozen) {
            g.loggedFrozen = g.frozen;
            events.accept("game " + g.game + (g.frozen ? ": boards differ at ply " + g.ply + ", play frozen"
                    : ": boards agree again at ply " + g.ply));
        }
    }

    /** A result without the players' names (privacy rule, protocol §11). */
    private String anonymous(Game g, String text) {
        String t = text;
        if (!g.opponent.name().isEmpty()) {
            t = t.replace(g.opponent.name(), "the opponent");
        }
        if (!selfName.isEmpty()) {
            t = t.replace(selfName, "the player");
        }
        return t;
    }

    private void save(Game g) {
        String text = SavedGame.write(g);
        if (!text.equals(g.savedText)) {
            store.save(SavedGame.name(g), text);
            g.savedText = text;
        }
    }

    /**
     * Brings back the saved games once the radio's contacts are known: each opponent is found by the saved 6-byte
     * key prefix. A message that was still being sent goes again (§7.3).
     */
    void load(List<Contact> contacts) {
        for (String text : store.loadAll().values()) {
            SavedGame.Loaded l = SavedGame.read(text, contacts, selfName);
            if (l == null || games.stream().anyMatch(x -> same(x.opponent, l.game().opponent)
                    && x.game.equals(l.game().game))) {
                continue;
            }
            Game g = l.game();
            g.savedText = text;
            games.add(g);
            g.waiting.addAll(l.waiting());
            if (l.myLastState() != null && !l.inFlightMove()) {
                g.myLast = new Delivery();
                g.myLast.restore(l.myLastState());
            }
            if (l.inFlightText() != null) {
                g.inFlightText = l.inFlightText();
                g.inFlightMove = l.inFlightMove();
                g.inFlightStartsSilence = l.inFlightStartsSilence();
                long deliveredAt = g.deliveredAt;
                track(g, out.restore(g.opponent, l.inFlightText(), l.inFlightAttempt(), l.inFlightState()),
                        l.inFlightMove(), l.inFlightStartsSilence());
                g.deliveredAt = deliveredAt;
            }
        }
        saveChanged();
    }

    void setSelf(byte[] key, String name) {
        selfKey = key.clone();
        selfName = name;
    }

    /** §7.1: at most one game message in flight per game; a later one waits until the earlier is delivered or seen. */
    private void sendInGame(Game g, GameMessage m) {
        sendInGame(g, m, false);
    }

    private void sendInGame(Game g, GameMessage m, boolean move) {
        queue(g, new Pending(m, move, false));
    }

    private void queue(Game g, Pending p) {
        if (g.waiting.isEmpty() && (g.inFlight == null || g.inFlight.isDone())) {
            go(g, p);
        } else {
            g.waiting.add(p);
        }
    }

    private void go(Game g, Pending p) {
        if (!p.request()) {
            g.lastSent = p.message();
        }
        sendTracked(g, GameCodec.encode(p.message()), p.move(), true);
    }

    /** §7.3 write-ahead: the game is saved with the message pending before the radio gets it. */
    private void sendTracked(Game g, String text, boolean move, boolean startsSilence) {
        g.inFlight = null;
        g.inFlightText = text;
        g.inFlightMove = move;
        g.inFlightStartsSilence = startsSilence;
        if (move) {
            g.myLast = null;
        }
        save(g);
        track(g, out.send(g.opponent, text), move, startsSilence);
    }

    /** Follows a sent game message: the next waiting one goes once it is delivered; the silence clock starts. */
    private void track(Game g, Delivery sent, boolean move, boolean startsSilence) {
        g.inFlight = sent;
        if (move) {
            g.myLast = sent;
        }
        sent.whenDone(() -> {
            if (startsSilence) {
                g.deliveredAt = scheduler.nowMillis();
            }
            Pending next = g.waiting.poll();
            if (next != null) {
                go(g, next);
            }
        });
    }

    /** Nudge allowed after 1 h of silence following "Delivered", at most every 30 min (protocol §7.4, §10). */
    static final long NUDGE_AFTER_MILLIS = 3_600_000;
    static final long NUDGE_EVERY_MILLIS = 30 * 60_000;
    /** The receiver answers the same nudge at most once per 60 s (protocol §7.4, §10). */
    static final long ANSWER_NUDGE_EVERY_MILLIS = 60_000;

    boolean canNudge(String opponentName) {
        Game g = game(opponentName);
        if (g == null || g.frozen || g.inFlight == null || g.inFlight.state() != MoveState.DELIVERED
                || g.lastSent == null) {
            return false;
        }
        long now = scheduler.nowMillis();
        long silentSince = Math.max(g.deliveredAt, g.lastHeard);
        return now - silentSince >= NUDGE_AFTER_MILLIS
                && (g.lastNudge == null || now - g.lastNudge >= NUDGE_EVERY_MILLIS);
    }

    /** §7.4: my last game message again, lower case; its delivery is now the one the player sees. */
    void nudge(String opponentName) {
        if (!canNudge(opponentName)) {
            return;
        }
        Game g = game(opponentName);
        g.lastNudge = scheduler.nowMillis();
        sendTracked(g, GameCodec.encode(confirm(g.lastSent)),
                g.lastSent instanceof GameMessage.Move, false); // the silence goes on: §10's 30 min apply
    }

    private static GameMessage confirm(GameMessage m) {
        if (m instanceof GameMessage.Move v) {
            return new GameMessage.Move(v.game(), v.ply(), v.from(), v.to(), v.promotion(), v.check(), true);
        } else if (m instanceof GameMessage.Draw d) {
            return new GameMessage.Draw(d.game(), d.ply(), d.action(), d.check(), true);
        } else if (m instanceof GameMessage.Resign r) {
            return new GameMessage.Resign(r.game(), r.ply(), r.check(), true);
        }
        throw new IllegalArgumentException("no confirm form: " + m);
    }

    private static int ply(GameMessage m) {
        if (m instanceof GameMessage.Move v) {
            return v.ply();
        } else if (m instanceof GameMessage.Draw d) {
            return d.ply();
        } else if (m instanceof GameMessage.Resign r) {
            return r.ply();
        }
        return -1;
    }

    private static boolean isConfirm(GameMessage m) {
        return m instanceof GameMessage.Move v && v.confirm() || m instanceof GameMessage.Draw d && d.confirm()
                || m instanceof GameMessage.Resign r && r.confirm();
    }

    /**
     * §7.4: after handling a lower-case message as the upper-case one, reply once: my own last message if it is newer
     * than the nudge, else K with my ply and chain. The same nudge is answered at most once per 60 s.
     */
    private void answerNudge(Game g, GameMessage nudge, String text) {
        long now = scheduler.nowMillis();
        Long last = g.answered.get(text);
        if (last != null && now - last < ANSWER_NUDGE_EVERY_MILLIS) {
            return;
        }
        g.answered.put(text, now);
        if (g.lastSent != null && ply(g.lastSent) > ply(nudge)) {
            out.send(g.opponent, GameCodec.encode(g.lastSent));
        } else {
            out.send(g.opponent, GameCodec.encode(new GameMessage.Status(g.game, g.ply, g.chain.check())));
        }
    }

    /** §6 rule 5: K equal = my last message seen; one behind = they lost it, send it once more; else out of sync. */
    private void receivedStatus(Game g, GameMessage.Status k) {
        if (k.ply() == g.ply && k.check().equals(g.chain.check())) {
            if (g.inFlight != null) {
                g.inFlight.seen();
            }
            if (!g.yourTurn() && g.result == null) {
                notices.add("Seen, " + g.opponent.name() + " to move");
            }
        } else if (k.ply() == g.ply - 1 && g.mine(g.ply) && k.ply() >= g.base
                && k.check().equals(g.chains.get(k.ply() - g.base).check())
                && g.lastSent != null) {
            out.send(g.opponent, GameCodec.encode(g.lastSent));
        } else {
            outOfSync(g);
        }
    }

    /** §8.3: {@code D o} at the current ply. */
    void offerDraw(String opponentName) {
        Game g = game(opponentName);
        if (g == null || g.result != null || g.frozen || g.myOffer != null && g.myOffer == g.ply) {
            return;
        }
        g.myOffer = g.ply;
        sendInGame(g, (
                new GameMessage.Draw(g.game, g.ply, GameMessage.DrawAction.OFFER, g.chain.check(), false)));
    }

    boolean drawOffered(String opponentName) {
        Game g = game(opponentName);
        return g != null && g.result == null && g.theirOffer != null;
    }

    /** {@code D a} with the offer's ply: the game is drawn here at once. */
    void acceptDraw(String opponentName) {
        Game g = game(opponentName);
        if (!drawOffered(opponentName)) {
            return;
        }
        g.result = DRAW_BY_AGREEMENT;
        g.endPly = g.theirOffer;
        sendInGame(g, (
                new GameMessage.Draw(g.game, g.theirOffer, GameMessage.DrawAction.ACCEPT, g.chain.check(), false)));
        g.theirOffer = null;
    }

    static final String DRAW_BY_AGREEMENT = "Draw by agreement";

    /** {@code D d} with the offer's ply. */
    void declineDraw(String opponentName) {
        Game g = game(opponentName);
        if (!drawOffered(opponentName)) {
            return;
        }
        sendInGame(g, (
                new GameMessage.Draw(g.game, g.theirOffer, GameMessage.DrawAction.DECLINE, g.chain.check(), false)));
        g.theirOffer = null;
    }

    boolean drawOfferOpen(String opponentName) {
        Game g = game(opponentName);
        return g != null && g.result == null && g.myOffer != null && g.myOffer == g.ply;
    }

    /** §8.3: R so the opponent knows, then the game is gone here; later messages get "game not found". */
    void abandon(String opponentName) {
        Game g = game(opponentName);
        if (g == null) {
            return;
        }
        resign(opponentName);
        remove(g);
    }

    /** A finished game is removed here, with its saved file; nothing goes on air (MES-20). */
    void closeFinished(String opponentName) {
        Game g = game(opponentName);
        if (g != null && g.result != null) {
            remove(g);
        }
    }

    private void closeFinishedWith(Contact c) {
        games.stream().filter(g -> same(g.opponent, c) && g.result != null).toList().forEach(this::remove);
    }

    private void remove(Game g) {
        games.remove(g);
        store.delete(SavedGame.name(g));
    }

    /** §8.3: the resigner's game is over at once, the opponent's when R arrives. */
    void resign(String opponentName) {
        Game g = game(opponentName);
        if (g == null || g.result != null) {
            return;
        }
        g.result = g.opponent.name() + " wins by resignation";
        g.endPly = g.ply;
        g.iResignedAt = g.ply;
        sendInGame(g, (new GameMessage.Resign(g.game, g.ply, g.chain.check(), false)));
    }

    void invite(Contact to, Colour colour) {
        // §8.1 precondition: one running game per opponent in v1; checked here, so nothing goes on air
        if (games.stream().anyMatch(g -> same(g.opponent, to) && g.result == null)
                || outgoing.stream().anyMatch(o -> same(o.to, to))) {
            notices.add("Busy");
            return;
        }
        // a rematch: never the finished game's ID, or the opponent would take the invite for a late copy of the old
        // one (§6.1); then the finished game makes way (MES-20)
        java.util.Set<String> old = new java.util.HashSet<>();
        games.stream().filter(g -> same(g.opponent, to)).forEach(g -> old.add(g.game));
        closeFinishedWith(to);
        int id = random.nextInt(4096);
        while (old.contains(Digits.two(id))) {
            id = (id + 1) % 4096;
        }
        String game = Digits.two(id);
        Outgoing o = new Outgoing(to, game, colour);
        outgoing.add(o);
        // §8.1: closed locally after 24 h; X c is sent only if the player chooses (not in v1's first cut)
        scheduler.schedule(INVITE_EXPIRY_MILLIS, () -> outgoing.remove(o));
        out.send(to, GameCodec.encode(new GameMessage.Invite(game, colour, PROTOCOL_VERSION, false)));
    }

    void accept(String fromName) {
        Incoming i = incoming.stream().filter(x -> x.from.name().equals(fromName)).findFirst().orElseThrow();
        incoming.remove(i);
        closeFinishedWith(i.from); // a rematch: the finished game makes way (MES-20)
        games.add(new Game(i.from, i.game, opposite(i.inviter), i.inviter));
        out.send(i.from, GameCodec.encode(new GameMessage.Accept(i.game, PROTOCOL_VERSION, false)));
    }

    /** Plays the player's move; false (nothing sent) if it is not their turn or the move is illegal. */
    boolean play(String opponentName, int from, int to, char promotion) {
        Game g = game(opponentName);
        if (g == null || g.result != null || g.frozen || !g.rules.isLegal(from, to, promotion)) { // the rules also refuse the side not to move
            return false;
        }
        g.apply(from, to, promotion);
        sendInGame(g, (
                new GameMessage.Move(g.game, g.ply, from, to, promotion, g.chain.check(), false)), true);
        return true;
    }

    String lastMove(String opponentName) {
        Game g = game(opponentName);
        return g == null ? null : g.lastMove;
    }

    String notCounted(String opponentName) {
        Game g = game(opponentName);
        return g == null ? null : g.notCounted;
    }

    String result(String opponentName) {
        Game g = game(opponentName);
        return g == null ? null : g.result;
    }

    /** The delivery of my last move to this opponent, or null. */
    Delivery myLast(String opponentName) {
        Game g = game(opponentName);
        return g == null ? null : g.myLast;
    }

    MoveState myMoveState(String opponentName) {
        Game g = game(opponentName);
        return g == null || g.myLast == null ? null : g.myLast.state();
    }

    private Game game(String opponentName) {
        return games.stream().filter(g -> g.opponent.name().equals(opponentName)).findFirst().orElse(null);
    }

    void decline(String fromName) {
        Incoming i = incoming.stream().filter(x -> x.from.name().equals(fromName)).findFirst().orElseThrow();
        incoming.remove(i);
        out.send(i.from, GameCodec.encode(new GameMessage.Close(i.game, GameMessage.CloseReason.DECLINED)));
    }

    /** At most one "game not found" per contact and game per hour (protocol §6 rules 1-2). */
    static final long NOT_FOUND_INTERVAL_MILLIS = 3_600_000;
    /** When "game not found" was last sent, by contact key and game. */
    private final java.util.Map<String, Long> notFoundSent = new java.util.HashMap<>();

    /** A text from a contact: a game message (true), or chat (false). */
    boolean received(Contact from, String text) {
        Optional<GameMessage> decoded = GameCodec.decode(text);
        if (decoded.isEmpty()) {
            return false;
        }
        GameMessage m = decoded.get();
        if (m instanceof GameMessage.Status k) {
            Game g = gameWith(from, k.game());
            if (g == null) {
                notFound(from, k.game());
            } else {
                receivedStatus(g, k);
            }
        } else if (m instanceof GameMessage.BoardRequest || m instanceof GameMessage.FullBoard) {
            Game g = gameWith(from, m.game());
            if (g == null) {
                notFound(from, m.game());
            } else if (m instanceof GameMessage.FullBoard f) {
                receivedFullBoard(g, f);
            } else {
                receivedBoardRequest(g, text);
            }
        } else {
            receivedGameMessage(from, m);
        }
        Game g = gameWith(from, m.game());
        if (g != null) {
            g.lastHeard = scheduler.nowMillis();
            if (isConfirm(m)) {
                answerNudge(g, m, text);
            }
        }
        return true;
    }

    private Game gameWith(Contact from, String game) {
        return games.stream().filter(x -> same(x.opponent, from) && x.game.equals(game)).findFirst().orElse(null);
    }

    private void receivedGameMessage(Contact from, GameMessage m) {
        if (m instanceof GameMessage.Invite i) {
            // a finished game with this player does not block a new one (MES-20), unless this is its own invite
            Game running = games.stream().filter(g -> same(g.opponent, from)
                    && (g.result == null || g.game.equals(i.game()))).findFirst().orElse(null);
            if (running != null) {
                if (!running.game.equals(i.game())) {
                    // §8.1: a game with this player is already running
                    out.send(from, GameCodec.encode(new GameMessage.Close(i.game(), GameMessage.CloseReason.BUSY)));
                } else if (i.confirm()) {
                    // §7.4: the inviter did not get our accept and asks; send it again
                    out.send(from, GameCodec.encode(new GameMessage.Accept(i.game(), PROTOCOL_VERSION, false)));
                } // else a duplicate of the invite we accepted: ignored (§6.1)
                return;
            }
            if (incoming.stream().anyMatch(x -> same(x.from, from) && x.game.equals(i.game()))) {
                return; // the same invite again: one dialog only (§6.1)
            }
            Outgoing mine = outgoing.stream().filter(o -> same(o.to, from)).findFirst().orElse(null);
            if (mine != null) {
                // §8.1, crossed invites: the losing invite is dropped silently on both sides
                if (!CrossInvite.theirsWins(mine.game, selfKey, i.game(), from.publicKey())) {
                    return;
                }
                outgoing.remove(mine);
            }
            incoming.add(new Incoming(from, i.game(), i.inviter()));
        } else if (m instanceof GameMessage.Accept a) {
            Outgoing o = outgoing.stream().filter(x -> same(x.to, from) && x.game.equals(a.game())).findFirst()
                    .orElse(null);
            if (o == null) {
                notFound(from, a.game()); // §8.1: an accept for an expired or unknown invite
                return;
            }
            outgoing.remove(o);
            games.add(new Game(from, o.game, o.colour, o.colour));
        } else if (m instanceof GameMessage.Move v) {
            Game g = games.stream().filter(x -> same(x.opponent, from) && x.game.equals(v.game())).findFirst()
                    .orElse(null);
            if (g == null) {
                Outgoing o = outgoing.stream().filter(x -> same(x.to, from) && x.game.equals(v.game())).findFirst()
                        .orElse(null);
                if (o == null) {
                    notFound(from, v.game()); // §6 rule 1
                    return;
                }
                // §8.1: the accept was lost; the accepter (White) moved, so the invite was accepted
                outgoing.remove(o);
                g = new Game(from, o.game, o.colour, o.colour);
                games.add(g);
            }
            if (g.result != null) {
                if (g.endPly != null && v.ply() == g.endPly + 1 && !g.mine(v.ply())) {
                    // §6.2: their move crossed my resignation or draw acceptance: shown, not counted
                    g.notCounted = Game.text(v.from(), v.to(), v.promotion());
                } else if (!isDuplicate(g, v)) {
                    notFound(from, v.game()); // §6 rule 2; a retry of the final move is only a duplicate
                }
                return;
            }
            receivedMove(g, v);
        } else if (m instanceof GameMessage.Draw d) {
            Game g = games.stream().filter(x -> same(x.opponent, from) && x.game.equals(d.game())).findFirst()
                    .orElse(null);
            if (g == null || g.result != null) {
                return;
            }
            if (d.action() == GameMessage.DrawAction.OFFER && d.ply() == g.ply) {
                g.theirOffer = d.ply();
            } else if (d.action() == GameMessage.DrawAction.ACCEPT && g.myOffer != null && d.ply() == g.myOffer) {
                if (d.ply() == g.ply - 1 && g.mine(g.ply)) {
                    g.takeBack(); // §6.2: accepted while my next move was on its way: the draw stands
                }
                if (d.ply() == g.ply) {
                    g.result = DRAW_BY_AGREEMENT;
                    g.endPly = d.ply();
                }
            } else if (d.action() == GameMessage.DrawAction.DECLINE && g.myOffer != null && d.ply() == g.myOffer) {
                g.myOffer = null;
                notices.add(from.name() + " declined the draw");
            } // §6.2: an accept for another ply is invalid and ignored
        } else if (m instanceof GameMessage.Resign r) {
            Game g = games.stream().filter(x -> same(x.opponent, from) && x.game.equals(r.game())).findFirst()
                    .orElse(null);
            if (g == null) {
                return;
            }
            if (g.result != null) {
                if (g.iResignedAt != null && theyResignedFirst(g, r.ply(), g.iResignedAt)) {
                    if (r.ply() == g.ply - 1 && g.mine(g.ply)) {
                        g.takeBack();
                    }
                    g.result = selfName + " wins by resignation";
                    g.endPly = r.ply();
                }
                g.iResignedAt = null; // decided: duplicates change nothing
                return;
            }
            if (r.ply() == g.ply - 1 && g.mine(g.ply)) {
                g.takeBack(); // §6.2: they resigned while my move was on its way: the resignation stands
            }
            if (r.ply() == g.ply) {
                g.result = selfName + " wins by resignation";
                g.endPly = r.ply();
            }
        } else if (m instanceof GameMessage.Close x) {
            for (Outgoing o : List.copyOf(outgoing)) {
                if (same(o.to, from) && o.game.equals(x.game())) {
                    String notice = switch (x.reason()) {
                        case DECLINED -> "Declined";
                        case VERSION -> from.name() + "'s client is not compatible";
                        case BUSY -> "Busy";
                        default -> null;
                    };
                    if (notice != null) {
                        outgoing.remove(o);
                        notices.add(notice);
                    }
                }
            }
            for (Game g : List.copyOf(games)) {
                if (same(g.opponent, from) && g.game.equals(x.game()) && g.ply == 0
                        && x.reason() == GameMessage.CloseReason.UNKNOWN_GAME) {
                    games.remove(g); // we accepted an invite the inviter no longer has
                    notices.add("Invite expired");
                }
            }
        }
    }

    /**
     * §6.2, both resign: the lower ply resigned first; at the same ply, the player who was to move there (the one who
     * plays the next ply) is recorded as resigning.
     */
    private static boolean theyResignedFirst(Game g, int theirs, int mine) {
        return theirs < mine || theirs == mine && !g.mine(theirs + 1);
    }

    /** {@code X GG u} at most once per contact and game per hour; never in answer to an X (§6 rules 1-2). */
    private void notFound(Contact to, String game) {
        String key = java.util.HexFormat.of().formatHex(to.publicKey()) + "/" + game;
        Long last = notFoundSent.get(key);
        long now = scheduler.nowMillis();
        if (last != null && now - last < NOT_FOUND_INTERVAL_MILLIS) {
            return;
        }
        notFoundSent.put(key, now);
        out.send(to, GameCodec.encode(new GameMessage.Close(game, GameMessage.CloseReason.UNKNOWN_GAME)));
    }

    /** §7.6: the player is told once, the board freezes, and the client sends nothing on its own. */
    private void outOfSync(Game g) {
        if (!g.frozen) {
            g.frozen = true;
            notices.add("Your board differs from " + g.opponent.name() + "'s");
        }
    }

    /** §7.6: the player asks for the opponent's board; it is sent like any game message (§7.1). */
    void askForBoard(String opponentName) {
        Game g = game(opponentName);
        if (g == null || !g.frozen || g.result != null) {
            return;
        }
        g.askedForBoard = true;
        queue(g, new Pending(new GameMessage.BoardRequest(g.game, g.ply, g.chain.check()), false, true));
    }

    /** §7.6: Q is answered with F automatically, at most once per 60 s; my own game goes on from that board. */
    private void receivedBoardRequest(Game g, String text) {
        long now = scheduler.nowMillis();
        Long last = g.answered.get(text);
        if (last != null && now - last < ANSWER_NUDGE_EVERY_MILLIS) {
            return;
        }
        g.answered.put(text, now);
        meshcorechess.game.Board board = g.rules.board();
        int ply = g.ply;
        boolean asked = g.askedForBoard;
        g.reset(ply, board);
        g.askedForBoard = asked; // both asked at once: their F still counts (tie rule below)
        g.frozen = asked;
        GameMessage.FullBoard f = new GameMessage.FullBoard(g.game, ply, board, g.chain.check());
        g.sentBoard = asked ? f : null;
        out.send(g.opponent, GameCodec.encode(f));
    }

    /**
     * §7.6: F counts only after I asked. If we both asked, both keep the same board: the higher ply, at equal ply
     * the one from the lower key prefix.
     */
    private void receivedFullBoard(Game g, GameMessage.FullBoard f) {
        if (!g.askedForBoard || !ChainHash.fullBoard(g.game, f.ply(), f.board()).check().equals(f.check())) {
            return;
        }
        GameMessage.FullBoard mine = g.sentBoard;
        g.sentBoard = null;
        if (mine != null && (mine.ply() > f.ply() || mine.ply() == f.ply() && Arrays.compareUnsigned(
                selfKey, 0, 6, g.opponent.publicKey(), 0, 6) < 0)) {
            g.frozen = false; // mine wins; I already went on from it
            g.askedForBoard = false;
        } else {
            g.reset(f.ply(), f.board());
        }
        notices.add("Repetitions before this point are not counted");
    }

    meshcorechess.game.Board position(String opponentName) {
        Game g = game(opponentName);
        return g == null ? null : g.rules.board();
    }

    boolean boardFrozen(String opponentName) {
        Game g = game(opponentName);
        return g != null && g.frozen;
    }

    /** §6 rule 3: the next ply, the opponent's turn, legal, and the same checksum after it. */
    private void receivedMove(Game g, GameMessage.Move v) {
        if (g.frozen) {
            return; // §7.6: nothing is applied until a full board arrives
        }
        if (v.ply() == (g.ply + 1) % 4096 && !g.yourTurn() && g.rules.isLegal(v.from(), v.to(), v.promotion())
                && g.chain.then(v.from(), v.to(), v.promotion()).check().equals(v.check())) {
            g.apply(v.from(), v.to(), v.promotion());
            if (g.myLast != null) {
                g.myLast.seen(); // their move is built on mine (§5)
            }
        } else if (!isDuplicate(g, v)) {
            // §6 rule 3: wrong ply, illegal move or another history: out of sync; recovery comes with MES-13
            outOfSync(g);
        }
    }

    /** §6.1: a move we already have at its ply (a retry whose first attempt arrived). Plies within ±2048 (§6.3). */
    private static boolean isDuplicate(Game g, GameMessage.Move v) {
        int back = Math.floorMod(g.ply - v.ply(), 4096);
        int ply = g.ply - back;
        return back < 2048 && ply > g.base
                && g.moves.get(ply - 1 - g.base).equals(v.from() + "," + v.to() + "," + (int) v.promotion());
    }

    void notice(String text) {
        notices.add(text);
    }

    List<String> notices() {
        return List.copyOf(notices);
    }

    List<String> invitesSent() {
        return outgoing.stream().map(o -> o.to.name()).toList();
    }

    List<InviteView> invites() {
        return incoming.stream().map(i -> new InviteView(i.from.name(), opposite(i.inviter))).toList();
    }

    List<GameView> games() {
        return games.stream()
                .map(g -> new GameView(g.opponent.name(), g.yours, g.yourTurn()))
                .toList();
    }

    /** The same contact: the first 6 bytes of the key, all a saved game keeps (§11), and all a message carries. */
    static boolean same(Contact a, Contact b) {
        return Arrays.equals(a.publicKey(), 0, 6, b.publicKey(), 0, 6);
    }

    /** The moves of the game with this opponent, as "e2-e4", from the start or the last full board. */
    List<String> review(String opponentName) {
        Game g = game(opponentName);
        if (g == null) {
            return List.of();
        }
        return g.moves.stream().map(m -> {
            String[] p = m.split(",");
            return Game.text(Integer.parseInt(p[0]), Integer.parseInt(p[1]), (char) Integer.parseInt(p[2]));
        }).toList();
    }

    private static String square(int i) {
        return "" + "abcdefgh".charAt(i % 8) + (i / 8 + 1);
    }

    private static Colour opposite(Colour c) {
        return c == Colour.WHITE ? Colour.BLACK : Colour.WHITE;
    }
}
