package meshcorechess.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import meshcorechess.companion.Command;
import meshcorechess.companion.CompanionCodec;
import meshcorechess.companion.FrameException;
import meshcorechess.companion.Response;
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
        this.link = link;
        this.scheduler = scheduler;
        this.games = new Games(this::sendText, random, scheduler);
    }

    /** Starts talking to the radio: identifies the client and reads the radio's contacts. */
    public void connect() {
        scheduler.post(this::open);
    }

    private void open() {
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
        if (state != State.RECONNECTING) {
            state = State.BUSY;
        }
        scheduler.schedule(backoff.next(), this::open);
    }

    /**
     * §7.5: the link dropped. Commands waiting for a reply are lost with it: a message whose SENT never came is sent
     * again (same attempt, fresh timestamp) once connected; anything else sent meanwhile waits for the link too.
     */
    private void closed() {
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
        scheduler.schedule(backoff.next(), this::open);
    }

    private void opened() {
        backoff.reset();
        contacts.clear();
        send(new Command.DeviceQuery(APP_PROTOCOL_VERSION));
    }

    /** The contacts read from the radio, in the radio's order. */
    public List<Contact> contacts() {
        return List.copyOf(contacts);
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
        Contact to = contacts.stream().filter(c -> c.name().equals(contactName)).findFirst().orElse(null);
        if (to == null) {
            // §8.1 precondition: without the contact the radio cannot encrypt the message
            games.notice(contactName + " is not in your radio's contacts");
            return;
        }
        games.invite(to, colour);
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
        games.accept(from);
    }

    /** Declines the invite from this contact. */
    public void decline(String from) {
        games.decline(from);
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
        return games.play(opponent, from, to, promotion);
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
        return chats.computeIfAbsent(java.util.HexFormat.of().formatHex(c.publicKey()), k -> new ArrayList<>());
    }

    /** Offers {@code opponent} a draw (protocol §8.3). */
    public void offerDraw(String opponent) {
        games.offerDraw(opponent);
    }

    /** Whether {@code opponent} has offered a draw that is still open. */
    public boolean drawOffered(String opponent) {
        return games.drawOffered(opponent);
    }

    /** Declines the open draw offer from {@code opponent}. */
    public void declineDraw(String opponent) {
        games.declineDraw(opponent);
    }

    /** Whether my draw offer to {@code opponent} is still open. */
    public boolean drawOfferOpen(String opponent) {
        return games.drawOfferOpen(opponent);
    }

    /** Accepts the open draw offer from {@code opponent}. */
    public void acceptDraw(String opponent) {
        games.acceptDraw(opponent);
    }

    /** A move that lost a crossing (protocol §6.2): shown, not counted; null if none. */
    public String notCounted(String opponent) {
        return games.notCounted(opponent);
    }

    /** Leaves the game with {@code opponent} for good: R on air, and the game is removed here (protocol §8.3). */
    public void abandon(String opponent) {
        games.abandon(opponent);
    }

    /** Whether the player may nudge {@code opponent} now (protocol §7.4, §10). */
    public boolean canNudge(String opponent) {
        return games.canNudge(opponent);
    }

    /** Sends the last game message to {@code opponent} again, asking for an answer (protocol §7.4). */
    public void nudge(String opponent) {
        games.nudge(opponent);
    }

    /** Whether the game with {@code opponent} is frozen because the boards differ (protocol §7.6). */
    public boolean boardFrozen(String opponent) {
        return games.boardFrozen(opponent);
    }

    /** Asks {@code opponent} for their board, after the boards differ (protocol §7.6). */
    public void askForBoard(String opponent) {
        games.askForBoard(opponent);
    }

    /** The position of the game with {@code opponent}, or null. */
    public meshcorechess.game.Board position(String opponent) {
        return games.position(opponent);
    }

    /** Resigns the game with {@code opponent} (protocol §8.3). */
    public void resign(String opponent) {
        games.resign(opponent);
    }

    /** Whether the player can send their last message to {@code opponent} again (protocol §7.2). */
    public boolean canRetry(String opponent) {
        Delivery d = games.myLast(opponent);
        return d != null && d.state() == MoveState.NOT_DELIVERED;
    }

    /** Sends the last message to {@code opponent} again, as a new sequence of attempts (protocol §7.2). */
    public void retry(String opponent) {
        if (!canRetry(opponent)) {
            return;
        }
        Sending s = sendings.get(games.myLast(opponent));
        s.delivery.retrying();
        s.done = false;
        s.attempt = 0;
        s.errors = 0;
        attempt(s);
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
        long now = (scheduler.nowMillis() + radioOffsetMillis) / 1000;
        lastTimestamp = Math.max(now, lastTimestamp + 1);
        awaitingReply.add(s);
        send(new Command.SendText(Arrays.copyOf(s.to.publicKey(), 6), 0, s.attempt, lastTimestamp, s.text));
    }

    /** No ACK in time: the next attempt; the last one floods after forgetting the path (protocol §7.1). */
    private void timedOut(Sending s) {
        if (s.done) {
            return;
        }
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
        s.done = true;
        s.delivery.gaveUp();
    }

    private Contact contactByPrefix(byte[] prefix) {
        return contacts.stream().filter(c -> Arrays.equals(Arrays.copyOf(c.publicKey(), 6), prefix)).findFirst()
                .orElse(null);
    }

    private void send(Command command) {
        link.send(CompanionCodec.encode(command));
    }

    private void handle(byte[] frame) {
        Response r;
        try {
            r = CompanionCodec.decode(frame);
        } catch (FrameException e) {
            return; // a malformed frame is ignored; logging comes with the log story
        }
        if (r instanceof Response.DeviceInfo d) {
            if (d.firmwareVersion() < MIN_FIRMWARE_VERSION) {
                state = State.FIRMWARE_TOO_OLD;
                return;
            }
            send(new Command.AppStart(APP_NAME));
        } else if (r instanceof Response.SelfInfo self) {
            games.setSelf(self.publicKey(), self.name());
            send(new Command.GetContacts());
        } else if (r instanceof Response.ContactInfo c) {
            contacts.add(new Contact(c.name(), c.publicKey()));
        } else if (r instanceof Response.EndOfContacts) {
            send(new Command.GetDeviceTime());
        } else if (r instanceof Response.CurrTime t) {
            radioOffsetMillis = t.epochSeconds() * 1000 - scheduler.nowMillis();
            state = State.CONNECTED;
            ready = true;
            // §7.5: the radio pushes nothing about messages queued while no app was connected: read them now
            fetching = true;
            send(new Command.SyncNextMessage());
            List<Runnable> pending = new ArrayList<>(whileDown);
            whileDown.clear();
            pending.forEach(Runnable::run);
        } else if (r instanceof Response.MessageWaiting) {
            if (!fetching) {
                fetching = true;
                send(new Command.SyncNextMessage());
            }
        } else if (r instanceof Response.ContactMessage m) {
            Contact from = contactByPrefix(m.fromPrefix());
            if (from != null) {
                if (!games.received(from, m.text())) {
                    chatWith(from).add(new ChatLine(false, m.text())); // not a game message: chat (§3)
                }
            }
            send(new Command.SyncNextMessage());
        } else if (r instanceof Response.NoMoreMessages) {
            fetching = false;
        } else if (r instanceof Response.Sent sent) {
            if (awaitingReply.poll() instanceof Sending s) {
                s.errors = 0;
                s.flooded = sent.flood();
                byAck.put(sent.expectedAck(), s);
                if (!s.done) {
                    s.timer = scheduler.schedule(sent.timeoutMillis() + ACK_MARGIN_MILLIS, () -> timedOut(s));
                }
            }
        } else if (r instanceof Response.Ok) {
            awaitingReply.poll(); // RESET_PATH done
        } else if (r instanceof Response.Error) {
            if (awaitingReply.poll() instanceof Sending s && !s.done) {
                // e.g. ERR_CODE_TABLE_FULL: wait and repeat the same attempt (protocol §7.1)
                if (++s.errors > ERROR_RETRIES) {
                    giveUp(s);
                } else {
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
                s.delivery.confirmed();
                if (!s.done) {
                    s.done = true;
                    s.timer.cancel();
                }
            }
        }
    }
}
