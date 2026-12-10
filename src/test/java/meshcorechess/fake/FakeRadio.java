package meshcorechess.fake;

import java.util.ArrayList;
import java.util.List;

import meshcorechess.link.RadioLink;

/**
 * A test double of a companion radio, at the frame level. It answers the commands the way the firmware does
 * (MeshCore commit 0ec90837, {@code examples/companion_radio/MyMesh.cpp}); each behaviour cites its source.
 * Frames travel through the virtual scheduler, so replies arrive asynchronously, like over Bluetooth.
 */
public final class FakeRadio {

    /** Firmware protocol version reported in DEVICE_INFO by default: the current firmware's (MyMesh.h:7). */
    public static final int FIRMWARE_VER_CODE = 14;

    private static final int CMD_APP_START = 1;
    private static final int CMD_GET_CONTACTS = 4;
    private static final int CMD_GET_DEVICE_TIME = 5;
    private static final int CMD_DEVICE_QUERY = 22;

    private static final int ADV_TYPE_CHAT = 1;
    /** Fictional radio clock at the start of every test: 2026-01-01 00:00:00 UTC. */
    private static final long START_EPOCH_SECONDS = 1_767_225_600L;

    private record FakeContact(String name, byte[] key, int type, long lastmod) {
    }

    private final String name;
    private final VirtualScheduler scheduler;
    private final List<FakeContact> contacts = new ArrayList<>();
    private final List<byte[]> framesFromApp = new ArrayList<>();
    private RadioLink.Events app;
    private final long startMillis;
    private int firmwareVersion = FIRMWARE_VER_CODE;
    private int refusalsLeft;
    private final List<Long> connectionAttemptTimes = new ArrayList<>();

    public FakeRadio(String name, VirtualScheduler scheduler, SimulatedMesh mesh) {
        this.name = name;
        this.scheduler = scheduler;
        this.startMillis = scheduler.nowMillis();
    }

    /** Makes the radio report another firmware protocol version in DEVICE_INFO. */
    public void setFirmwareVersion(int versionCode) {
        this.firmwareVersion = versionCode;
    }

    /**
     * The radio is connected to another app for the next {@code times} connection attempts (a companion radio takes
     * one client at a time), then accepts. {@link Integer#MAX_VALUE} = always busy.
     */
    public void busyFor(int times) {
        this.refusalsLeft = times;
    }

    /** How many times an app has tried to open a connection to this radio. */
    public int connectionAttempts() {
        return connectionAttemptTimes.size();
    }

    /** When each connection attempt happened, in scheduler milliseconds. */
    public List<Long> connectionAttemptTimes() {
        return List.copyOf(connectionAttemptTimes);
    }

    public void addContact(String contactName) {
        contacts.add(new FakeContact(contactName, FakeKeys.forName(contactName), ADV_TYPE_CHAT,
                START_EPOCH_SECONDS + contacts.size() + 1));
    }

    /** The link the client uses to reach this radio. */
    public RadioLink link() {
        return new RadioLink() {
            @Override
            public void open(Events events) {
                scheduler.post(() -> {
                    connectionAttemptTimes.add(scheduler.nowMillis());
                    if (refusalsLeft > 0) {
                        refusalsLeft--;
                        events.failed(Failure.BUSY);
                        return;
                    }
                    app = events;
                    events.opened();
                });
            }

            @Override
            public void send(byte[] frame) {
                byte[] copy = frame.clone();
                scheduler.post(() -> handle(copy));
            }
        };
    }

    /** Every frame the app has sent to this radio, in order. */
    public List<byte[]> framesFromApp() {
        return List.copyOf(framesFromApp);
    }

    private void handle(byte[] f) {
        framesFromApp.add(f);
        int code = f[0] & 0xff;
        if (code == CMD_DEVICE_QUERY && f.length >= 2) {
            reply(FakeFrames.deviceInfo(firmwareVersion, 350, 40, 123456, "3 Dec 2026", "Fake Radio",
                    "v1.19.0", false, 0));
        } else if (code == CMD_APP_START && f.length >= 8) {
            reply(FakeFrames.selfInfo(new FakeFrames.SelfInfo(name, FakeKeys.forName(name), ADV_TYPE_CHAT, 10, 22,
                    0, 0, 0, 0, 0, 0, 869_618, 62_500, 8, 8)));
        } else if (code == CMD_GET_CONTACTS) {
            // MyMesh.cpp:1229-1250 start the iterator; checkSerialInterface (2563-2586) then sends one
            // contact per loop and END_OF_CONTACTS with the most recent lastmod.
            reply(FakeFrames.contactsStart(contacts.size()));
            long mostRecent = 0;
            for (FakeContact c : contacts) {
                reply(FakeFrames.contact(c.name, c.key, c.type, 0, FakeFrames.Route.UNKNOWN, START_EPOCH_SECONDS,
                        0, 0, c.lastmod));
                mostRecent = Math.max(mostRecent, c.lastmod);
            }
            reply(FakeFrames.endOfContacts(mostRecent));
        } else if (code == CMD_GET_DEVICE_TIME) {
            reply(FakeFrames.currTime(START_EPOCH_SECONDS + (scheduler.nowMillis() - startMillis) / 1000));
        } else {
            reply(FakeFrames.error(FakeFrames.ERR_CODE_UNSUPPORTED_CMD));
        }
    }

    private void reply(byte[] frame) {
        scheduler.post(() -> app.frame(frame));
    }
}
