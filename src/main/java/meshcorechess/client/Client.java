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

    private final RadioLink link;
    private final Scheduler scheduler;
    private final List<Contact> contacts = new ArrayList<>();

    public Client(RadioLink link, Scheduler scheduler) {
        this.link = link;
        this.scheduler = scheduler;
        link.onFrame(frame -> scheduler.post(() -> handle(frame)));
    }

    /** Starts talking to the radio: identifies the client and reads the radio's contacts. */
    public void connect() {
        scheduler.post(() -> {
            contacts.clear();
            send(new Command.DeviceQuery(APP_PROTOCOL_VERSION));
        });
    }

    /** The contacts read from the radio, in the radio's order. */
    public List<Contact> contacts() {
        return List.copyOf(contacts);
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
        if (r instanceof Response.DeviceInfo) {
            send(new Command.AppStart(APP_NAME));
        } else if (r instanceof Response.SelfInfo) {
            send(new Command.GetContacts());
        } else if (r instanceof Response.ContactInfo c) {
            contacts.add(new Contact(c.name(), c.publicKey()));
        } else if (r instanceof Response.EndOfContacts) {
            send(new Command.GetDeviceTime());
        }
    }
}
