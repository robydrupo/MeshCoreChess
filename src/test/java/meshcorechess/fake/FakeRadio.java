package meshcorechess.fake;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import meshcorechess.link.RadioLink;

/**
 * A test double of a companion radio, at the frame level. It answers the commands the way the firmware does
 * (MeshCore commit 0ec90837, {@code examples/companion_radio/MyMesh.cpp}); each behaviour cites its source.
 * Frames travel through the virtual scheduler, so replies arrive asynchronously, like over Bluetooth.
 */
public final class FakeRadio implements SimulatedMesh.Node {

    /** Firmware protocol version reported in DEVICE_INFO by default: the current firmware's (MyMesh.h:7). */
    public static final int FIRMWARE_VER_CODE = 14;

    private static final int CMD_APP_START = 1;
    private static final int CMD_SEND_TXT_MSG = 2;
    private static final int CMD_SYNC_NEXT_MESSAGE = 10;
    private static final int CMD_RESET_PATH = 13;
    private static final int ERR_CODE_NOT_FOUND = 2;
    /** MyMesh.cpp:137. */
    private static final int ERR_CODE_TABLE_FULL = 3;

    /** MyMesh.h:62. */
    private static final int OFFLINE_QUEUE_SIZE = 16;
    /** MyMesh.h:261. */
    private static final int EXPECTED_ACK_TABLE_SIZE = 8;
    /** MyMesh.cpp:108-111. */
    private static final int SEND_TIMEOUT_BASE_MILLIS = 500;
    private static final int DIRECT_SEND_PERHOP_FACTOR = 6;
    private static final int DIRECT_SEND_PERHOP_EXTRA_MILLIS = 250;
    private static final int FLOOD_SEND_TIMEOUT_FACTOR = 16;
    /** Delay of the reciprocal path return (Mesh.cpp:177). */
    private static final int RECIPROCAL_PATH_DELAY = 500;
    /** BaseChatMesh.cpp:10. */
    private static final int TXT_ACK_DELAY = 200;
    /** Fictional: every packet takes 100 ms on air (the firmware asks the radio chip, getEstAirtimeFor). */
    static final int AIRTIME_MILLIS = 100;
    /** Fictional SNR of every received packet. */
    private static final double SNR = 10.0;
    private static final int CMD_GET_CONTACTS = 4;
    private static final int CMD_GET_DEVICE_TIME = 5;
    private static final int CMD_DEVICE_QUERY = 22;

    private static final int ADV_TYPE_CHAT = 1;
    /** Fictional radio clock at the start of every test: 2026-01-01 00:00:00 UTC. */
    private static final long START_EPOCH_SECONDS = 1_767_225_600L;

    /** A contact as the radio stores it; {@code outPath} = the repeaters' 1-byte hashes, null = unknown. */
    private static final class FakeContact {
        final String name;
        final byte[] key;
        final int type;
        final long lastmod;
        List<Byte> outPath;

        FakeContact(String name, byte[] key, int type, long lastmod, List<Byte> outPath) {
            this.name = name;
            this.key = key;
            this.type = type;
            this.lastmod = lastmod;
            this.outPath = outPath;
        }
    }

    /** One row of the expected-ACK table (MyMesh.cpp:1146-1151). */
    private static final class ExpectedAck {
        byte[] ack;
        long sentMillis;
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
    private final SimulatedMesh mesh;
    private final byte[] key;
    private final ExpectedAck[] expectedAcks = new ExpectedAck[EXPECTED_ACK_TABLE_SIZE];
    private int nextAckIdx;
    private final List<byte[]> offlineQueue = new ArrayList<>();
    private final Set<String> seenPackets = new HashSet<>();
    private int failingSends;
    /** The Bluetooth link is down and connection attempts fail (dropped and kept down, or the radio booting). */
    private boolean linkDown;
    /** Counts link drops: a frame queued for an app whose link has since dropped is lost. */
    private int linkGeneration;
    /** The link dropped and no app has connected since: frames the app writes are lost. */
    private boolean linkDropped;

    public FakeRadio(String name, VirtualScheduler scheduler, SimulatedMesh mesh) {
        this(name, FakeKeys.forName(name), scheduler, mesh);
    }

    /**
     * A second radio holding another node's key, e.g. that player's old install: what it sends looks, to everyone
     * else, as if it came from {@code keyOwner}.
     */
    public static FakeRadio withKeyOf(String name, String keyOwner, VirtualScheduler scheduler, SimulatedMesh mesh) {
        return new FakeRadio(name, FakeKeys.forName(keyOwner), scheduler, mesh);
    }

    private FakeRadio(String name, byte[] key, VirtualScheduler scheduler, SimulatedMesh mesh) {
        this.name = name;
        this.scheduler = scheduler;
        this.startMillis = scheduler.nowMillis();
        this.mesh = mesh;
        this.key = key;
        for (int i = 0; i < expectedAcks.length; i++) {
            expectedAcks[i] = new ExpectedAck();
        }
        mesh.register(this);
    }

    @Override
    public String name() {
        return name;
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
                START_EPOCH_SECONDS + contacts.size() + 1, null));
    }

    /**
     * A contact that is not a person: {@code type} 2 = repeater, 3 = room server, 4 = sensor
     * (ADV_TYPE_*, src/helpers/AdvertDataHelpers.h:7-11 at 0ec90837). Route unknown.
     */
    public void addNode(String nodeName, int type) {
        contacts.add(new FakeContact(nodeName, FakeKeys.forName(nodeName), type,
                START_EPOCH_SECONDS + contacts.size() + 1, null));
    }

    /** A contact that is a direct neighbour: its route is known and has no hops. */
    public void addNeighbour(String contactName) {
        contacts.add(new FakeContact(contactName, FakeKeys.forName(contactName), ADV_TYPE_CHAT,
                START_EPOCH_SECONDS + contacts.size() + 1, List.of()));
    }

    /** A contact whose stored route goes through these repeaters, in order from this radio. */
    public void addContactVia(String contactName, String... repeaters) {
        List<Byte> path = new ArrayList<>();
        for (String r : repeaters) {
            path.add(FakeKeys.forName(r)[0]);
        }
        contacts.add(new FakeContact(contactName, FakeKeys.forName(contactName), ADV_TYPE_CHAT,
                START_EPOCH_SECONDS + contacts.size() + 1, List.copyOf(path)));
    }

    /** The stored route to an existing contact now goes through these repeaters, in order from this radio. */
    public void setRoute(String contactName, String... repeaters) {
        FakeContact c = contactByKey(FakeKeys.forName(contactName));
        List<Byte> path = new ArrayList<>();
        for (String r : repeaters) {
            path.add(FakeKeys.forName(r)[0]);
        }
        c.outPath = List.copyOf(path);
    }

    /** The next {@code n} sends are refused with ERR_CODE_TABLE_FULL (no packet free, MyMesh.cpp:1144-1145). */
    public void failNextSends(int n) {
        this.failingSends = n;
    }

    /** The link the client uses to reach this radio. */
    public RadioLink link() {
        return new RadioLink() {
            @Override
            public void open(Events events) {
                scheduler.post(() -> {
                    connectionAttemptTimes.add(scheduler.nowMillis());
                    if (linkDown) {
                        events.failed(Failure.NOT_FOUND);
                        return;
                    }
                    if (refusalsLeft > 0) {
                        refusalsLeft--;
                        events.failed(Failure.BUSY);
                        return;
                    }
                    app = events;
                    linkDropped = false;
                    events.opened();
                });
            }

            @Override
            public void send(byte[] frame) {
                if (linkDropped) {
                    return; // a write on a dropped Bluetooth link does not reach the radio
                }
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
            reply(FakeFrames.selfInfo(new FakeFrames.SelfInfo(name, key, ADV_TYPE_CHAT, 10, 22,
                    0, 0, 0, 0, 0, 0, 869_618, 62_500, 8, 8)));
        } else if (code == CMD_GET_CONTACTS) {
            // MyMesh.cpp:1229-1250 start the iterator; checkSerialInterface (2563-2586) then sends one
            // contact per loop and END_OF_CONTACTS with the most recent lastmod.
            reply(FakeFrames.contactsStart(contacts.size()));
            long mostRecent = 0;
            for (FakeContact c : contacts) {
                FakeFrames.Route route = c.outPath == null ? FakeFrames.Route.UNKNOWN
                        : new FakeFrames.Route(c.outPath.size(), 1, bytes(c.outPath));
                reply(FakeFrames.contact(c.name, c.key, c.type, 0, route, START_EPOCH_SECONDS, 0, 0, c.lastmod));
                mostRecent = Math.max(mostRecent, c.lastmod);
            }
            reply(FakeFrames.endOfContacts(mostRecent));
        } else if (code == CMD_SEND_TXT_MSG && f.length >= 14) {
            sendText(f);
        } else if (code == CMD_SYNC_NEXT_MESSAGE) {
            // MyMesh.cpp:1406-1414: oldest queued frame, or NO_MORE_MESSAGES
            reply(offlineQueue.isEmpty() ? FakeFrames.noMoreMessages() : offlineQueue.remove(0));
        } else if (code == CMD_RESET_PATH && f.length >= 33) {
            // MyMesh.cpp:1308-1318: forget the route, OK; unknown contact: NOT_FOUND
            FakeContact c = contactByKey(Arrays.copyOfRange(f, 1, 33));
            if (c == null) {
                reply(FakeFrames.error(ERR_CODE_NOT_FOUND));
            } else {
                c.outPath = null;
                reply(FakeFrames.ok());
            }
        } else if (code == CMD_GET_DEVICE_TIME) {
            reply(FakeFrames.currTime(START_EPOCH_SECONDS + (scheduler.nowMillis() - startMillis) / 1000));
        } else {
            reply(FakeFrames.error(FakeFrames.ERR_CODE_UNSUPPORTED_CMD));
        }
    }

    /** CMD_SEND_TXT_MSG (MyMesh.cpp:1121-1165, BaseChatMesh::sendMessage 486-505). */
    private void sendText(byte[] f) {
        int txtType = f[1] & 0xff;
        int attempt = f[2] & 0xff;
        long timestamp = u32(f, 3);
        FakeContact to = contactByPrefix(Arrays.copyOfRange(f, 7, 13));
        if (to == null) {
            reply(FakeFrames.error(ERR_CODE_NOT_FOUND));
            return;
        }
        if (txtType != FakeFrames.TXT_TYPE_PLAIN) {
            reply(FakeFrames.error(FakeFrames.ERR_CODE_UNSUPPORTED_CMD)); // the client only sends plain text
            return;
        }
        if (failingSends > 0) {
            // no packet free: sendMessage fails, nothing goes on air and no ACK is expected (MyMesh.cpp:1144-1146)
            failingSends--;
            reply(FakeFrames.error(ERR_CODE_TABLE_FULL));
            return;
        }
        String text = new String(f, 13, f.length - 13, StandardCharsets.UTF_8);
        boolean flood = to.outPath == null; // no out_path: flood (BaseChatMesh.cpp:493-501); no region set, so unscoped
        byte[] ack = ackHash(timestamp, attempt, text, key);
        ExpectedAck row = expectedAcks[nextAckIdx];
        row.ack = ack;
        row.sentMillis = scheduler.nowMillis();
        nextAckIdx = (nextAckIdx + 1) % EXPECTED_ACK_TABLE_SIZE;

        MeshPacket p = MeshPacket.dm(flood, flood ? List.of() : to.outPath, key, to.key, timestamp, attempt, text);
        seenPackets.add(p.id());
        mesh.transmit(scheduler, this, p);
        int hops = flood ? 0 : to.outPath.size();
        long estTimeout = flood
                ? SEND_TIMEOUT_BASE_MILLIS + (long) FLOOD_SEND_TIMEOUT_FACTOR * AIRTIME_MILLIS
                : SEND_TIMEOUT_BASE_MILLIS
                        + (long) (AIRTIME_MILLIS * DIRECT_SEND_PERHOP_FACTOR + DIRECT_SEND_PERHOP_EXTRA_MILLIS) * (hops + 1);
        reply(FakeFrames.sent(flood, u32(ack, 0), estTimeout));
    }

    /**
     * A packet heard on air (Mesh::onRecvPacket). A direct packet with hops still to go is only for its next hop, and
     * a companion does not forward (allowPacketForward, MyMesh.cpp:474, repeat off by default); ACKs are checked
     * against the expected-ACK table; other packets count only when addressed to this radio. Each packet is handled
     * once (Mesh.cpp:94-142).
     */
    @Override
    public void hear(MeshPacket p) {
        if (!p.flood() && !p.path().isEmpty()) {
            return;
        }
        if (p.kind().equals("ACK")) {
            receiveAck(p.ack());
            return;
        }
        if (!Arrays.equals(p.dest(), key) || contactByKey(p.src()) == null) {
            return; // not for us, or not a contact: cannot be decrypted, no ACK (Mesh.cpp:147-186)
        }
        if (!seenPackets.add(p.id())) {
            return; // already seen
        }
        if (p.kind().equals("DM")) {
            receiveText(p);
        } else if (p.kind().equals("PATH")) {
            receivePathReturn(p);
        }
    }

    /** A text message for this radio (BaseChatMesh::onPeerDataRecv 238-267, MyMesh::queueMessage 427-460). */
    private void receiveText(MeshPacket p) {
        FakeContact from = contactByKey(p.src());
        // path byte: the flood's hop count, or 0xff if it came direct (MyMesh.cpp:442)
        byte[] frame = FakeFrames.contactMessageV3(p.src(), SNR, p.flood() ? p.path().size() : FakeFrames.PATH_DIRECT,
                p.timestamp(), p.text());
        if (offlineQueue.size() < OFFLINE_QUEUE_SIZE) {
            offlineQueue.add(frame);
        } // else: full and no channel messages to evict: the new message is dropped (MyMesh.cpp:225-241)
        if (app != null) {
            reply(FakeFrames.messageWaiting());
        }
        byte[] ack = ackHash(p.timestamp(), p.attempt(), p.text(), p.src());
        if (p.flood()) {
            // the ACK rides in a flooded path return that tells the sender the way here (BaseChatMesh.cpp:258-262)
            MeshPacket back = MeshPacket.pathReturn(true, List.of(), key, from.key, p.path(), ack);
            scheduler.schedule(TXT_ACK_DELAY, () -> mesh.transmit(scheduler, this, back));
            return;
        }
        // sendAckTo (BaseChatMesh.cpp:44-58): direct if we know the way back, else flood; multi_acks is 0 by
        // default (CommonCLI.h:47)
        scheduler.schedule(TXT_ACK_DELAY, () -> {
            boolean flood = from.outPath == null;
            mesh.transmit(scheduler, this, MeshPacket.ack(flood, flood ? List.of() : from.outPath, key, ack));
        });
    }

    /**
     * A path return for this radio (onContactPathRecv, BaseChatMesh.cpp:364-376): store the route, push PATH_UPDATED,
     * process the ACK it carries; if it came by flood, send a reciprocal path return directly along the new route,
     * carrying the path it came by (Mesh.cpp:173-178).
     */
    private void receivePathReturn(MeshPacket p) {
        FakeContact from = contactByKey(p.src());
        from.outPath = List.copyOf(p.innerPath());
        if (app != null) {
            reply(FakeFrames.pathUpdated(p.src()));
        }
        if (p.ack() != null) {
            receiveAck(p.ack());
        }
        if (p.flood()) {
            MeshPacket reciprocal = MeshPacket.pathReturn(false, from.outPath, key, from.key, p.path(), null);
            scheduler.schedule(RECIPROCAL_PATH_DELAY, () -> mesh.transmit(scheduler, this, reciprocal));
        }
    }

    /** processAck (MyMesh.cpp:404-425): a matching ACK is pushed once, then forgotten. */
    private void receiveAck(byte[] ack) {
        for (ExpectedAck row : expectedAcks) {
            if (row.ack != null && Arrays.equals(row.ack, ack)) {
                if (app != null) {
                    reply(FakeFrames.sendConfirmed(u32(ack, 0), scheduler.nowMillis() - row.sentMillis));
                }
                row.ack = null;
                return;
            }
        }
    }

    /** SHA-256(timestamp LE, attempt & 3, text, sender key)[0..4] (BaseChatMesh.cpp:466-473, 255). */
    private static byte[] ackHash(long timestamp, int attempt, String text, byte[] senderKey) {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            d.update(new byte[] {(byte) timestamp, (byte) (timestamp >> 8), (byte) (timestamp >> 16),
                (byte) (timestamp >> 24), (byte) (attempt & 3)});
            d.update(text.getBytes(StandardCharsets.UTF_8));
            d.update(senderKey);
            return Arrays.copyOf(d.digest(), 4);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private FakeContact contactByPrefix(byte[] prefix) {
        for (FakeContact c : contacts) {
            if (Arrays.equals(Arrays.copyOf(c.key, prefix.length), prefix)) {
                return c;
            }
        }
        return null;
    }

    private FakeContact contactByKey(byte[] k) {
        return contacts.stream().filter(c -> Arrays.equals(c.key, k)).findFirst().orElse(null);
    }

    private static byte[] bytes(List<Byte> path) {
        byte[] b = new byte[path.size()];
        for (int i = 0; i < b.length; i++) {
            b[i] = path.get(i);
        }
        return b;
    }

    private static long u32(byte[] b, int at) {
        return (b[at] & 0xffL) | (b[at + 1] & 0xffL) << 8 | (b[at + 2] & 0xffL) << 16 | (b[at + 3] & 0xffL) << 24;
    }

    private void reply(byte[] frame) {
        RadioLink.Events to = app;
        int generation = linkGeneration;
        if (to != null) {
            scheduler.post(() -> {
                if (generation == linkGeneration) {
                    to.frame(frame); // a frame for a link that has dropped since is lost
                }
            });
        }
    }

    /**
     * The Bluetooth link drops, after the commands the radio already got are handled; their replies, and any push
     * until an app connects again, are lost: the radio writes frames only while connected (MyMesh.cpp:456, 572, 616).
     * The app may connect again at once.
     */
    public void dropLink() {
        scheduler.post(() -> {
            RadioLink.Events was = app;
            app = null;
            linkGeneration++;
            linkDropped = true;
            if (was != null) {
                was.closed();
            }
        });
    }

    /** The link drops and stays down: connection attempts fail until {@link #linkBack()}. */
    public void linkDown() {
        dropLink();
        scheduler.post(() -> linkDown = true);
    }

    public void linkBack() {
        linkDown = false;
    }

    /**
     * The radio hears an advert from {@code contactName}: for a known contact it pushes PUSH_CODE_ADVERT with the
     * key, only while an app is connected (onDiscoveredContact, MyMesh.cpp:359-367). The advert itself is the other
     * node's transmission and is not added to the air log.
     */
    public void hearAdvertFrom(String contactName) {
        FakeContact c = contacts.stream().filter(x -> x.name.equals(contactName)).findFirst().orElse(null);
        if (c != null && app != null) {
            reply(FakeFrames.advert(c.key));
        }
    }

    /** How long the fake takes to boot: off air and not connectable meanwhile (fictional figure). */
    public static final long BOOT_MILLIS = 5_000;

    /**
     * The radio restarts: the link drops, and what lives only in RAM is lost: the offline queue (MyMesh.cpp:225-245),
     * the expected-ACK table (MyMesh.cpp:1146-1151) and the seen-packets table. Contacts and their learned paths are
     * in flash (saved 5 s after a change: MyMesh.cpp:396-401, 112; DataStore.cpp:308-310) and stay. The clock is
     * kept (the client does not set it: MES-14 open item).
     */
    public void restart() {
        linkDown();
        scheduler.post(() -> {
            mesh.remove(name);
            offlineQueue.clear();
            for (ExpectedAck row : expectedAcks) {
                row.ack = null;
            }
            seenPackets.clear();
        });
        scheduler.schedule(BOOT_MILLIS, () -> {
            mesh.restore(name);
            linkDown = false;
        });
    }

    /**
     * The app's connection drops (e.g. the app is closed): the radio pushes nothing while no app is connected
     * ({@code _serial->isConnected()} checks, MyMesh.cpp:456, 572, 616) and keeps queueing messages. The app can open
     * the link again later.
     */
    public void disconnectApp() {
        app = null;
    }
}
