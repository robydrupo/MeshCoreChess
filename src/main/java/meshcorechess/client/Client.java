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
        });
    }

    private void openFailed() {
        state = State.BUSY;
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

    /** The player's games. */
    public List<GameView> games() {
        return games.games();
    }

    /**
     * Sends a plain text message. Every transmission gets a fresh, strictly increasing timestamp in radio time, so the
     * mesh never drops it as already seen (protocol §2, §7.1).
     */
    private void sendText(Contact to, String text) {
        long now = (scheduler.nowMillis() + radioOffsetMillis) / 1000;
        lastTimestamp = Math.max(now, lastTimestamp + 1);
        send(new Command.SendText(Arrays.copyOf(to.publicKey(), 6), 0, 0, lastTimestamp, text));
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
            games.setSelfKey(self.publicKey());
            send(new Command.GetContacts());
        } else if (r instanceof Response.ContactInfo c) {
            contacts.add(new Contact(c.name(), c.publicKey()));
        } else if (r instanceof Response.EndOfContacts) {
            send(new Command.GetDeviceTime());
        } else if (r instanceof Response.CurrTime t) {
            radioOffsetMillis = t.epochSeconds() * 1000 - scheduler.nowMillis();
            state = State.CONNECTED;
        } else if (r instanceof Response.MessageWaiting) {
            if (!fetching) {
                fetching = true;
                send(new Command.SyncNextMessage());
            }
        } else if (r instanceof Response.ContactMessage m) {
            Contact from = contactByPrefix(m.fromPrefix());
            if (from != null) {
                games.received(from, m.text());
            }
            send(new Command.SyncNextMessage());
        } else if (r instanceof Response.NoMoreMessages) {
            fetching = false;
        }
    }
}
