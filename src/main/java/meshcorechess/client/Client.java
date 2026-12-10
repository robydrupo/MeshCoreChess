package meshcorechess.client;

import java.util.ArrayList;
import java.util.List;

import meshcorechess.companion.Command;
import meshcorechess.companion.CompanionCodec;
import meshcorechess.companion.FrameException;
import meshcorechess.companion.Response;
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

    public Client(RadioLink link, Scheduler scheduler) {
        this.link = link;
        this.scheduler = scheduler;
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
        } else if (r instanceof Response.SelfInfo) {
            send(new Command.GetContacts());
        } else if (r instanceof Response.ContactInfo c) {
            contacts.add(new Contact(c.name(), c.publicKey()));
        } else if (r instanceof Response.EndOfContacts) {
            send(new Command.GetDeviceTime());
        } else if (r instanceof Response.CurrTime) {
            state = State.CONNECTED;
        }
    }
}
