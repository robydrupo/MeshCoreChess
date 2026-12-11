package meshcorechess.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import meshcorechess.companion.Command;
import meshcorechess.companion.CompanionCodec;
import meshcorechess.companion.FrameException;
import meshcorechess.companion.Response;
import meshcorechess.game.GameCodec;
import meshcorechess.game.GameMessage;
import meshcorechess.game.GameMessage.Colour;
import meshcorechess.link.RadioLink;
import meshcorechess.time.Scheduler;

/**
 * The chess client's connection to its radio. All work runs on the scheduler, one task at a time.
 *
 * <p>Connecting sends one command at a time and waits for its reply: DEVICE_QUERY (must come first, it sets the
 * format of incoming messages), APP_START, GET_CONTACTS, GET_DEVICE_TIME.
 */
public final class Client {

    /** The protocol version this client speaks: 3 = messages with SNR (V3 frames). */
    static final int APP_PROTOCOL_VERSION = 3;
    static final String APP_NAME = "MeshCoreChess";
    /** A contact that is a person (ADV_TYPE_CHAT, src/helpers/AdvertDataHelpers.h:8 at 0ec90837). */
    static final int ADV_TYPE_CHAT = 1;
    /** Oldest firmware protocol version the client accepts: companion 1.10 (owner's choice, MES-4). */
    static final int MIN_FIRMWARE_VERSION = 8;

    private enum State {
        CONNECTING("Connecting"),
        BUSY("Radio busy (another app is connected)"),
        RECONNECTING("Reconnecting"),
        FIRMWARE_TOO_OLD("Radio firmware too old"),
        CONNECTED("Connected");

        final String text;

        State(String text) {
            this.text = text;
        }
    }

    private final RadioLink link;
    private final Scheduler scheduler;
    private final List<Contact> contacts = new ArrayList<>();
    private State state = State.CONNECTING;
    private final Backoff backoff = new Backoff();
    private final Games games;
    private final Log log;
    /** The radio's own name (SELF_INFO), in memory only. */
    private String selfName = "";
    /** The saved games were read (once, after the first connection's contacts). */
    private boolean loaded;
    /** Radio clock minus scheduler clock, from CURR_TIME. */
    private long radioOffsetMillis;
    private long lastTimestamp;
    private boolean fetching;
    /** Connected and through the handshake: commands can go to the radio. */
    private boolean ready;
    /** What was to be sent while the link was down or not ready, in order (§7.5). */
    private final List<Runnable> whileDown = new ArrayList<>();
    /** Longest text the radio sends (BaseChatMesh.h:8, protocol §1). */
    static final int MAX_TEXT_BYTES = 160;
    /** Chat panels by contact key, in memory only. */
    private final java.util.Map<String, List<ChatLine>> chats = new java.util.HashMap<>();

    /** ACK wait per attempt on top of the radio's est_timeout (protocol §10). */
    static final long ACK_MARGIN_MILLIS = 2_000;
    /** Wait before repeating an attempt the radio refused (protocol §7.1, §10). */
    static final long ERROR_RETRY_MILLIS = 5_000;
    /** Repeats of a refused attempt; one more refusal and the message is not delivered (owner's choice, MES-9). */
    static final int ERROR_RETRIES = 3;
    /** The last attempt (attempts 0-3, never above 3: protocol §2, §7.1). */
    static final int LAST_ATTEMPT = 3;

    /** One message being sent, through its attempts (protocol §7.1). */
    private static final class Sending {
        final Contact to;
        final String text;
        final Delivery delivery;
        int attempt;
        int errors;
        boolean flooded;
        boolean done;
        Scheduler.Cancellable timer;

        Sending(Contact to, String text) {
            this.to = to;
            this.text = text;
            this.delivery = new Delivery();
        }
    }

    /** A CMD_RESET_PATH waiting for its reply. */
    private record Reset(Contact to) {
    }

    /** Commands waiting for their reply, in order (the radio replies in order): a Sending or a Reset. */
    private final java.util.ArrayDeque<Object> awaitingReply = new java.util.ArrayDeque<>();
    /** Messages by every ACK the radio expects for one of their attempts (from SENT). */
    private final java.util.Map<Long, Sending> byAck = new java.util.HashMap<>();
    private final java.util.Map<Delivery, Sending> sendings = new java.util.IdentityHashMap<>();

    public Client(RadioLink link, Scheduler scheduler) {
        this(link, scheduler, new java.security.SecureRandom());
    }

    /** {@code random} gives the game IDs (protocol §3.2): tests pass a seeded one. */
    public Client(RadioLink link, Scheduler scheduler, java.util.Random random) {
        this(link, scheduler, random, meshcorechess.store.GameStore.none(), Log.none());
    }

    /** With a store for saved games (protocol §7.3, §11) and a log (codes, sizes and timings only). */
    public Client(RadioLink link, Scheduler scheduler, java.util.Random random, meshcorechess.store.GameStore store,
            Log log) {
        this.link = link;
        this.scheduler = scheduler;
        this.log = log;
        this.games = new Games(new Games.Out() {
            @Override
            public Delivery send(Contact to, String text) {
                return sendText(to, text);
            }

            @Override
            public Delivery restore(Contact to, String text, int attempt, MoveState state) {
                return restoreText(to, text, attempt, state);
            }
        }, random, scheduler, store);
        games.onEvent(e -> log("GAME", e));
    }

    private static final java.time.format.DateTimeFormatter TIME = java.time.format.DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(java.time.ZoneId.systemDefault());

    /**
     * One log line: date and time, a topic, then plain words (MES-19). Moves may be logged (owner's decision); node
     * names, keys and chat text never are (protocol §11).
     */
    private void log(String topic, String text) {
        log.line(TIME.format(java.time.Instant.ofEpochMilli(scheduler.nowMillis())) + " "
                + String.format("%-6s", topic) + " " + text);
    }

    private static String bytes(int n) {
        return n + (n == 1 ? " byte" : " bytes");
    }

    /** What a message is, for the log: a game message by its kind, or a chat message by its size only. */
    private static String describe(String text, boolean squares) {
        java.util.Optional<GameMessage> decoded = GameCodec.decode(text);
        if (decoded.isEmpty()) {
            return "chat message (" + bytes(text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length) + ")";
        }
        GameMessage m = decoded.get();
        String d;
        if (m instanceof GameMessage.Invite i) {
            d = "invite, inviter plays " + i.inviter().name().toLowerCase(java.util.Locale.ROOT) + " (game "
                    + i.game() + ")";
        } else if (m instanceof GameMessage.Accept a) {
            d = "accept (game " + a.game() + ")";
        } else if (m instanceof GameMessage.Close c) {
            d = "close, " + c.reason().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ') + " (game "
                    + c.game() + ")";
        } else if (m instanceof GameMessage.Move v) {
            d = "move " + (squares ? Games.Game.text(v.from(), v.to(), v.promotion()) + " " : "") + "at ply "
                    + v.ply() + " (game " + v.game() + ")";
        } else if (m instanceof GameMessage.Draw w) {
            d = "draw " + w.action().name().toLowerCase(java.util.Locale.ROOT) + " at ply " + w.ply() + " (game "
                    + w.game() + ")";
        } else if (m instanceof GameMessage.Resign r) {
            d = "resignation at ply " + r.ply() + " (game " + r.game() + ")";
        } else if (m instanceof GameMessage.Status k) {
            d = "status at ply " + k.ply() + " (game " + k.game() + ")";
        } else if (m instanceof GameMessage.BoardRequest q) {
            d = "request for the board at ply " + q.ply() + " (game " + q.game() + ")";
        } else if (m instanceof GameMessage.FullBoard f) {
            d = "full board at ply " + f.ply() + " (game " + f.game() + ")";
        } else {
            d = "game message";
        }
        boolean confirm = m instanceof GameMessage.Invite i && i.confirm() || m instanceof GameMessage.Accept a
                && a.confirm() || m instanceof GameMessage.Move v && v.confirm() || m instanceof GameMessage.Draw w
                && w.confirm() || m instanceof GameMessage.Resign r && r.confirm();
        return confirm ? d + ", asking for an answer" : d;
    }

    /** Starts talking to the radio: identifies the client and reads the radio's contacts. */
    public void connect() {
        log("APP", "client started, game protocol " + Games.PROTOCOL_VERSION);
        scheduler.post(this::open);
    }

    private void open() {
        log("LINK", "connecting to the radio");
        link.open(new RadioLink.Events() {
            @Override
            public void opened() {
                scheduler.post(Client.this::opened);
            }

            @Override
            public void failed(RadioLink.Failure reason) {
                scheduler.post(Client.this::openFailed);
            }

            @Override
            public void frame(byte[] frame) {
                scheduler.post(() -> handle(frame));
            }

            @Override
            public void closed() {
                scheduler.post(Client.this::closed);
            }
        });
    }

    private void openFailed() {
        log("LINK", "could not connect (the radio is off, out of reach or busy with another app)");
        if (state != State.RECONNECTING) {
            state = State.BUSY;
        }
        long wait = backoff.next();
        log("LINK", "next try in " + wait + " ms");
        scheduler.schedule(wait, this::open);
    }

    /**
     * §7.5: the link dropped. Commands waiting for a reply are lost with it: a message whose SENT never came is sent
     * again (same attempt, fresh timestamp) once connected; anything else sent meanwhile waits for the link too.
     */
    private void closed() {
        log("LINK", "lost" + (awaitingReply.isEmpty() ? "" : "; " + awaitingReply.size()
                + " command(s) had no reply yet and will be sent again"));
        ready = false;
        fetching = false;
        state = State.RECONNECTING;
        List<Runnable> again = new ArrayList<>();
        for (Object waiting : awaitingReply) {
            if (waiting instanceof Sending s) {
                again.add(() -> {
                    if (!s.done) {
                        attempt(s);
                    }
                });
            } else if (waiting instanceof Reset r) {
                again.add(() -> resetPath(r.to()));
            }
        }
        awaitingReply.clear();
        whileDown.addAll(0, again);
        long wait = backoff.next();
        log("LINK", "next try in " + wait + " ms");
        scheduler.schedule(wait, this::open);
    }

    private void opened() {
        log("LINK", "connected; reading the radio");
        backoff.reset();
        contacts.clear();
        send(new Command.DeviceQuery(APP_PROTOCOL_VERSION));
    }

    /** The contacts read from the radio, in the radio's order. */
    public List<Contact> contacts() {
        return List.copyOf(contacts);
    }

    /** The radio's own name, once connected ("" before). */
    public String selfName() {
        return selfName;
    }

    /** What the player is told about the connection. */
    public String status() {
        return state.text;
    }

    /** Whether a game can be started: connected to a radio the client supports. */
    public boolean canStartGame() {
        return state == State.CONNECTED;
    }

    /** Invites a contact to a new game; the player plays {@code colour}. */
    public void invite(String contactName, Colour colour) {
        log("PLAYER", "invites a contact, playing " + colour.name().toLowerCase(java.util.Locale.ROOT));
        Contact to = contacts.stream().filter(c -> c.name().equals(contactName)).findFirst().orElse(null);
        if (to == null) {
            // §8.1 precondition: without the contact the radio cannot encrypt the message
            games.notice(contactName + " is not in your radio's contacts");
            return;
        }
        games.invite(to, colour);
        games.saveChanged();
    }

    /** The contacts the player has invited, still waiting for an answer. */
    public List<String> invitesSent() {
        return games.invitesSent();
    }

    /** Invites received and not answered yet. */
    public List<InviteView> invites() {
        return games.invites();
    }

    /** Accepts the invite from this contact. */
    public void accept(String from) {
        log("PLAYER", "accepts an invite");
        games.accept(from);
        games.saveChanged();
    }

    /** Declines the invite from this contact. */
    public void decline(String from) {
        log("PLAYER", "declines an invite");
        games.decline(from);
        games.saveChanged();
    }

    /** What the player has been told about invites and games, oldest first. */
    public List<String> notices() {
        return games.notices();
    }

    /**
     * Plays a move in the game with this opponent: squares 0 (a1) to 63 (h8), {@code promotion} 'q', 'r', 'b', 'n'
     * or 0. Returns false, and sends nothing, if it is not the player's turn or the move is illegal.
     */
    public boolean play(String opponent, int from, int to, char promotion) {
        log("PLAYER", "plays " + Games.Game.text(from, to, promotion));
        boolean played = games.play(opponent, from, to, promotion);
        if (!played) {
            log("PLAYER", "the move was refused: not their turn, illegal, or no game");
        }
        games.saveChanged();
        return played;
    }

    /**
     * The game summary the screen shows, one line each (MES-23): who and which colour, whose move or how it ended,
     * the last move's state, what is not counted. With no game: what to do next. The same words in every app.
     */
    public List<String> summary(String opponent) {
        GameView g = opponent == null ? null
                : games().stream().filter(v -> v.opponent().equals(opponent)).findFirst().orElse(null);
        if (g == null) {
            List<String> sent = invitesSent();
            return List.of(sent.isEmpty() ? "No game. Pick a contact and invite them."
                    : "Waiting for " + String.join(", ", sent) + " to answer.");
        }
        List<String> lines = new ArrayList<>();
        lines.add("Against " + opponent + ", you play " + (g.yourColour() == Colour.WHITE ? "White" : "Black"));
        String result = result(opponent);
        if (result != null) {
            lines.add(result);
        } else if (boardFrozen(opponent)) {
            lines.add("Your board differs from " + opponent + "'s: ask for theirs, or resign.");
        } else {
            lines.add(g.yourTurn() ? "Your move" : opponent + " to move");
        }
        MoveState last = myMoveState(opponent);
        if (last != null) {
            lines.add("Your last move: " + last.label());
        }
        String notCounted = notCounted(opponent);
        if (notCounted != null) {
            lines.add("Not counted: " + notCounted);
        }
        return lines;
    }

    /**
     * The actions the player can take now on the game with this opponent (MES-23), the rules the desktop window
     * used: a running game can be resigned, a draw offered unless one is open or the boards differ, an offer
     * answered; boards that differ can be resolved by asking; a finished game can only be closed.
     */
    public java.util.Set<Action> actions(String opponent) {
        java.util.Set<Action> a = java.util.EnumSet.noneOf(Action.class);
        if (opponent == null || games().stream().noneMatch(v -> v.opponent().equals(opponent))) {
            return a;
        }
        boolean running = result(opponent) == null;
        boolean frozen = running && boardFrozen(opponent);
        if (running) {
            a.add(Action.RESIGN);
        } else {
            a.add(Action.CLOSE_GAME); // kept to review until closed (MES-20)
        }
        if (running && !frozen && !drawOfferOpen(opponent)) {
            a.add(Action.OFFER_DRAW);
        }
        if (running && drawOffered(opponent)) {
            a.add(Action.ACCEPT_DRAW);
            a.add(Action.DECLINE_DRAW);
        }
        if (running && canNudge(opponent)) {
            a.add(Action.NUDGE);
        }
        if (canRetry(opponent)) {
            a.add(Action.RETRY);
        }
        if (frozen) {
            a.add(Action.ASK_FOR_BOARD);
        }
        return a;
    }

    /** Takes one of the {@link #actions(String) actions}; one not available now does nothing. */
    public void act(String opponent, Action action) {
        if (!actions(opponent).contains(action)) {
            return;
        }
        switch (action) {
            case RESIGN -> resign(opponent);
            case OFFER_DRAW -> offerDraw(opponent);
            case ACCEPT_DRAW -> acceptDraw(opponent);
            case DECLINE_DRAW -> declineDraw(opponent);
            case NUDGE -> nudge(opponent);
            case RETRY -> retry(opponent);
            case ASK_FOR_BOARD -> askForBoard(opponent);
            case CLOSE_GAME -> closeGame(opponent);
        }
    }

    /** The moves of the game with this opponent, read-only, as "e2-e4" (finished games stay to be reviewed). */
    public List<String> review(String opponent) {
        return games.review(opponent);
    }

    /** The last move played in the game with this opponent, as "e2-e4" ("e7-e8=q"), or null before the first. */
    public String lastMove(String opponent) {
        return games.lastMove(opponent);
    }

    /** What the player knows about their last move in the game with this opponent, or null if none yet. */
    public MoveState myMoveState(String opponent) {
        return games.myMoveState(opponent);
    }

    /** How the game with this opponent ended, e.g. "Draw by stalemate", or null while it goes on. */
    /** Sends a chat text to {@code contact}; false if it cannot be sent (protocol §1: at most 160 bytes). */
    public boolean sendChat(String contact, String text) {
        Contact to = contacts.stream().filter(c -> c.name().equals(contact)).findFirst().orElse(null);
        int bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        // the radio takes at most 160 bytes and reads the text up to the first 0x00 (protocol §1)
        if (to == null || bytes == 0 || bytes > MAX_TEXT_BYTES || text.indexOf('\0') >= 0) {
            return false;
        }
        log("PLAYER", "sends a chat message");
        chatWith(to).add(new ChatLine(true, text));
        sendText(to, text);
        return true;
    }

    /** The chat panel with {@code contact}, oldest first. */
    public List<ChatLine> chat(String contact) {
        Contact c = contacts.stream().filter(x -> x.name().equals(contact)).findFirst().orElse(null);
        return c == null ? List.of() : List.copyOf(chatWith(c));
    }

    private List<ChatLine> chatWith(Contact c) {
        return chats.computeIfAbsent(Bytes.hex(c.publicKey()), k -> new ArrayList<>());
    }

    /** Offers {@code opponent} a draw (protocol §8.3). */
    public void offerDraw(String opponent) {
        log("PLAYER", "offers a draw");
        games.offerDraw(opponent);
        games.saveChanged();
    }

    /** Whether {@code opponent} has offered a draw that is still open. */
    public boolean drawOffered(String opponent) {
        return games.drawOffered(opponent);
    }

    /** Declines the open draw offer from {@code opponent}. */
    public void declineDraw(String opponent) {
        log("PLAYER", "declines a draw");
        games.declineDraw(opponent);
        games.saveChanged();
    }

    /** Whether my draw offer to {@code opponent} is still open. */
    public boolean drawOfferOpen(String opponent) {
        return games.drawOfferOpen(opponent);
    }

    /** Accepts the open draw offer from {@code opponent}. */
    public void acceptDraw(String opponent) {
        log("PLAYER", "accepts a draw");
        games.acceptDraw(opponent);
        games.saveChanged();
    }

    /** A move that lost a crossing (protocol §6.2): shown, not counted; null if none. */
    public String notCounted(String opponent) {
        return games.notCounted(opponent);
    }

    /** Leaves the game with {@code opponent} for good: R on air, and the game is removed here (protocol §8.3). */
    public void abandon(String opponent) {
        log("PLAYER", "abandons a game");
        games.abandon(opponent);
        games.saveChanged();
    }

    /** Closes the finished game with {@code opponent}: removed here, nothing sent (MES-20). */
    public void closeGame(String opponent) {
        log("PLAYER", "closes a finished game");
        games.closeFinished(opponent);
    }

    /** Whether the player may nudge {@code opponent} now (protocol §7.4, §10). */
    public boolean canNudge(String opponent) {
        return games.canNudge(opponent);
    }

    /** Sends the last game message to {@code opponent} again, asking for an answer (protocol §7.4). */
    public void nudge(String opponent) {
        log("PLAYER", "nudges the opponent");
        games.nudge(opponent);
        games.saveChanged();
    }

    /** Whether the game with {@code opponent} is frozen because the boards differ (protocol §7.6). */
    public boolean boardFrozen(String opponent) {
        return games.boardFrozen(opponent);
    }

    /** Asks {@code opponent} for their board, after the boards differ (protocol §7.6). */
    public void askForBoard(String opponent) {
        log("PLAYER", "asks for the opponent's board");
        games.askForBoard(opponent);
        games.saveChanged();
    }

    /** The position of the game with {@code opponent}, or null. */
    public meshcorechess.game.Board position(String opponent) {
        return games.position(opponent);
    }

    /** Resigns the game with {@code opponent} (protocol §8.3). */
    public void resign(String opponent) {
        log("PLAYER", "resigns");
        games.resign(opponent);
        games.saveChanged();
    }

    /** Whether the player can send their last message to {@code opponent} again (protocol §7.2). */
    public boolean canRetry(String opponent) {
        Delivery d = games.myLast(opponent);
        return d != null && d.state() == MoveState.NOT_DELIVERED;
    }

    /** At most one automatic resend per opponent in this time (protocol §7.2, §10). */
    static final long HEARD_RESEND_EVERY_MILLIS = 10 * 60_000;
    /** When a message to a contact was last resent because they were heard, by key prefix (in memory only). */
    private final java.util.Map<String, Long> heardResends = new java.util.HashMap<>();

    /** §7.2: the opponent was heard (advert or a message): a move "Not delivered" goes again, once per 10 min. */
    private void heard(Contact c) {
        if (!canRetry(c.name())) {
            return;
        }
        String key = Bytes.hex(c.publicKey(), 0, 6);
        Long last = heardResends.get(key);
        long now = scheduler.nowMillis();
        if (last != null && now - last < HEARD_RESEND_EVERY_MILLIS) {
            return;
        }
        heardResends.put(key, now);
        log("SEND", "the opponent was heard: sending the last message again");
        retry(c.name());
    }

    /** Sends the last message to {@code opponent} again, as a new sequence of attempts (protocol §7.2). */
    public void retry(String opponent) {
        log("PLAYER", "retries the last message");
        if (!canRetry(opponent)) {
            return;
        }
        Sending s = sendings.get(games.myLast(opponent));
        log("SEND", describe(s.text, false) + ": sending again from attempt 0");
        s.delivery.retrying();
        s.done = false;
        s.attempt = 0;
        s.errors = 0;
        attempt(s);
        games.saveChanged();
    }

    public String result(String opponent) {
        return games.result(opponent);
    }

    /** The player's games. */
    public List<GameView> games() {
        return games.games();
    }

    /**
     * Sends a plain text message. Every transmission gets a fresh, strictly increasing timestamp in radio time, so the
     * mesh never drops it as already seen (protocol §2, §7.1).
     */
    private Delivery sendText(Contact to, String text) {
        Sending s = new Sending(to, text);
        sendings.put(s.delivery, s);
        attempt(s);
        return s.delivery;
    }

    private void attempt(Sending s) {
        if (!ready) {
            whileDown.add(() -> {
                if (!s.done) {
                    attempt(s);
                }
            });
            return;
        }
        s.delivery.attempt = s.attempt;
        long now = (scheduler.nowMillis() + radioOffsetMillis) / 1000;
        lastTimestamp = Math.max(now, lastTimestamp + 1);
        awaitingReply.add(s);
        log("SEND", describe(s.text, true) + ": attempt " + s.attempt + " to the radio");
        send(new Command.SendText(Arrays.copyOf(s.to.publicKey(), 6), 0, s.attempt, lastTimestamp, s.text));
    }

    /** No ACK in time: the next attempt; the last one floods after forgetting the path (protocol §7.1). */
    private void timedOut(Sending s) {
        timedOutAttempt(s);
        games.saveChanged();
    }

    private void timedOutAttempt(Sending s) {
        if (s.done) {
            return;
        }
        log("SEND", describe(s.text, false) + ": no ACK for attempt " + s.attempt);
        if (s.attempt == LAST_ATTEMPT) {
            giveUp(s);
            return;
        }
        s.attempt++;
        if (s.attempt == LAST_ATTEMPT && !s.flooded) {
            resetPath(s.to);
        }
        attempt(s);
    }

    private void resetPath(Contact to) {
        if (!ready) {
            whileDown.add(() -> resetPath(to));
            return;
        }
        awaitingReply.add(new Reset(to));
        send(new Command.ResetPath(to.publicKey()));
    }

    private void giveUp(Sending s) {
        log("SEND", describe(s.text, false) + ": not delivered");
        s.done = true;
        s.delivery.gaveUp();
    }

    private Contact contactByPrefix(byte[] prefix) {
        return contacts.stream().filter(c -> Arrays.equals(Arrays.copyOf(c.publicKey(), 6), prefix)).findFirst()
                .orElse(null);
    }

    private void send(Command command) {
        byte[] frame = CompanionCodec.encode(command);
        log("RADIO", "to radio: " + CompanionCodec.commandName(frame) + ", " + bytes(frame.length));
        link.send(frame);
    }

    /** §7.3: a message saved before a restart; one still being sent goes again from its attempt. */
    private Delivery restoreText(Contact to, String text, int attempt, MoveState state) {
        Sending s = new Sending(to, text);
        sendings.put(s.delivery, s);
        s.attempt = attempt;
        s.delivery.attempt = attempt;
        s.delivery.restore(state);
        log("SEND", describe(text, false) + ": restored from the saved game, " + state.label());
        if (state == MoveState.SENDING) {
            attempt(s);
        } else {
            s.done = true;
        }
        return s.delivery;
    }

    private void handle(byte[] frame) {
        log("RADIO", "from radio: " + CompanionCodec.replyName(frame) + ", " + bytes(frame.length));
        handleFrame(frame);
        games.saveChanged();
    }

    private void handleFrame(byte[] frame) {
        Response r;
        try {
            r = CompanionCodec.decode(frame);
        } catch (FrameException e) {
            log("RADIO", "a frame the client cannot read was ignored");
            return;
        }
        if (r instanceof Response.DeviceInfo d) {
            if (d.firmwareVersion() < MIN_FIRMWARE_VERSION) {
                log("LINK", "radio firmware too old: version " + d.firmwareVersion() + ", needs "
                        + MIN_FIRMWARE_VERSION);
                state = State.FIRMWARE_TOO_OLD;
                return;
            }
            log("LINK", "radio firmware version " + d.firmwareVersion());
            send(new Command.AppStart(APP_NAME));
        } else if (r instanceof Response.SelfInfo self) {
            games.setSelf(self.publicKey(), self.name());
            selfName = self.name();
            send(new Command.GetContacts());
        } else if (r instanceof Response.ContactInfo c) {
            if (c.type() == ADV_TYPE_CHAT) { // repeaters, room servers and sensors cannot play (MES-20)
                contacts.add(new Contact(c.name(), c.publicKey()));
            }
        } else if (r instanceof Response.EndOfContacts) {
            send(new Command.GetDeviceTime());
        } else if (r instanceof Response.CurrTime t) {
            radioOffsetMillis = t.epochSeconds() * 1000 - scheduler.nowMillis();
            state = State.CONNECTED;
            ready = true;
            log("LINK", "ready; contacts who can play: " + contacts.size() + "; radio clock " + (radioOffsetMillis >= 0 ? "+" : "")
                    + radioOffsetMillis / 1000 + " s from this computer's");
            // §7.5: the radio pushes nothing about messages queued while no app was connected: read them now
            fetching = true;
            send(new Command.SyncNextMessage());
            List<Runnable> pending = new ArrayList<>(whileDown);
            whileDown.clear();
            pending.forEach(Runnable::run);
            if (!loaded) {
                loaded = true;
                games.load(contacts); // §7.3: a message still being sent goes again now
            }
        } else if (r instanceof Response.MessageWaiting) {
            if (!fetching) {
                fetching = true;
                send(new Command.SyncNextMessage());
            }
        } else if (r instanceof Response.ContactMessage m) {
            Contact from = contactByPrefix(m.fromPrefix());
            log("RECV", from == null ? "a message from a node not in the contacts, ignored"
                    : describe(m.text(), true));
            if (from != null) {
                if (!games.received(from, m.text())) {
                    chatWith(from).add(new ChatLine(false, m.text())); // not a game message: chat (§3)
                }
                heard(from); // after the message: if it shows my move arrived, nothing is resent
            }
            send(new Command.SyncNextMessage());
        } else if (r instanceof Response.NoMoreMessages) {
            fetching = false;
        } else if (r instanceof Response.Advert a) {
            Contact from = contactByPrefix(Arrays.copyOf(a.publicKey(), 6));
            if (from != null) {
                log("RECV", "advert from a contact");
                heard(from);
            }
        } else if (r instanceof Response.Sent sent) {
            if (awaitingReply.poll() instanceof Sending s) {
                s.errors = 0;
                s.flooded = sent.flood();
                byAck.put(sent.expectedAck(), s);
                log("SEND", describe(s.text, false) + ": radio sent attempt " + s.attempt + " "
                        + (sent.flood() ? "by flood" : "direct") + ", ACK wait " + (sent.timeoutMillis()
                        + ACK_MARGIN_MILLIS) + " ms (radio's " + sent.timeoutMillis() + " ms + "
                        + ACK_MARGIN_MILLIS + ")");
                if (!s.done) {
                    s.timer = scheduler.schedule(sent.timeoutMillis() + ACK_MARGIN_MILLIS, () -> timedOut(s));
                }
            }
        } else if (r instanceof Response.Ok) {
            awaitingReply.poll(); // RESET_PATH done
        } else if (r instanceof Response.Error) {
            if (awaitingReply.poll() instanceof Sending s && !s.done) {
                // e.g. ERR_CODE_TABLE_FULL: wait and repeat the same attempt (protocol §7.1)
                Response.Error err = (Response.Error) r;
                if (++s.errors > ERROR_RETRIES) {
                    log("SEND", describe(s.text, false) + ": radio refused it (error " + err.code() + ")");
                    giveUp(s);
                } else {
                    log("SEND", describe(s.text, false) + ": radio refused it (error " + err.code()
                            + "), again in " + ERROR_RETRY_MILLIS + " ms");
                    scheduler.schedule(ERROR_RETRY_MILLIS, () -> {
                        if (!s.done) {
                            attempt(s);
                        }
                    });
                }
            }
        } else if (r instanceof Response.SendConfirmed c) {
            Sending s = byAck.get(c.ack()); // an ACK for any attempt means delivered (protocol §7.1)
            if (s != null) {
                log("SEND", describe(s.text, false) + ": delivered after " + c.roundTripMillis()
                        + " ms (ACK" + (s.done ? ", already settled" : "") + ")");
                s.delivery.confirmed();
                if (!s.done) {
                    s.done = true;
                    s.timer.cancel();
                }
            }
        }
    }
}
