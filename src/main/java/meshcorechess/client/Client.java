package meshcorechess.client;

import java.util.ArrayList;
import java.util.List;

import meshcorechess.companion.CompanionFrames;
import meshcorechess.link.RadioLink;
import meshcorechess.time.Scheduler;

/**
 * The chess client's connection to its radio. All work runs on the scheduler, one task at a time.
 *
 * <p>Connecting sends one command at a time and waits for its reply: DEVICE_QUERY (must come first, it sets the
 * format of incoming messages), APP_START, GET_CONTACTS, GET_DEVICE_TIME.
 */
public final class Client {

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
            link.send(CompanionFrames.deviceQuery());
        });
    }

    /** The contacts read from the radio, in the radio's order. */
    public List<Contact> contacts() {
        return List.copyOf(contacts);
    }

    private void handle(byte[] frame) {
        if (frame.length == 0) {
            return;
        }
        switch (frame[0] & 0xff) {
            case CompanionFrames.RESP_CODE_DEVICE_INFO -> link.send(CompanionFrames.appStart());
            case CompanionFrames.RESP_CODE_SELF_INFO -> link.send(CompanionFrames.getContacts());
            case CompanionFrames.RESP_CODE_CONTACT -> contacts.add(CompanionFrames.decodeContact(frame));
            case CompanionFrames.RESP_CODE_END_OF_CONTACTS -> link.send(CompanionFrames.getDeviceTime());
            default -> { }
        }
    }
}
