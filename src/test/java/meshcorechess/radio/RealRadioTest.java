package meshcorechess.radio;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import meshcorechess.ble.BlePeripheral;
import meshcorechess.ble.BleRadioLink;
import meshcorechess.ble.RadioScanner;
import meshcorechess.companion.Command;
import meshcorechess.companion.CompanionCodec;
import meshcorechess.companion.Response;
import meshcorechess.link.RadioLink;

/**
 * Tests on the owner's real radio (MES-18). Never part of ./gradlew test: run by the owner with ./gradlew radioTest.
 * Output is codes, sizes and timings only: no names, keys or message text are printed or saved.
 *
 * <ul>
 * <li>-Pradio=NAME: the radio to use, its Bluetooth name as the radio chooser shows it.</li>
 * <li>-Psend=yes -Pcontact=NAME: also the transmitting test, 3 messages in all to that contact.</li>
 * <li>-Plistener=NAME: optional, a second radio of the owner's nearby that reports the size on air.</li>
 * </ul>
 */
@Tag("radio")
class RealRadioTest {

    /** Text messages carry 11 characters: one 16-byte block on air (protocol §4, §12). */
    private static final String FIRST = "MCC test 01";
    private static final String SECOND = "MCC test 02";
    /** PUSH_CODE_LOG_RX_DATA: [0x88, snr, rssi, raw packet] (MyMesh.cpp ~292). */
    private static final int LOG_RX_DATA = 0x88;

    @Test
    void connectsAndReadsTheContactsWithoutTransmitting() throws Exception {
        try (Session s = Session.open(required("radio"))) {
            int contacts = s.handshake().size();
            System.out.println("radio: firmware version code " + s.firmwareVersion + ", contacts " + contacts);
            assertTrue(s.firmwareVersion >= 8, "the client needs firmware version code 8 or later");
        }
    }

    /** At most 3 messages on air (and their ACKs), only with -Psend=yes. */
    @Test
    void confirmsSection12OnAir() throws Exception {
        assumeTrue("yes".equals(System.getProperty("send")), "transmitting needs -Psend=yes");
        String contactName = required("contact");
        String listenerName = System.getProperty("listener");
        try (Session s = Session.open(required("radio"));
                Session listener = listenerName == null || listenerName.isBlank() ? null : Session.open(listenerName)) {
            Response.ContactInfo contact = s.handshake().stream().filter(c -> c.name().equals(contactName))
                    .findFirst().orElse(null);
            assertNotNull(contact, "no such contact on the radio");
            byte[] prefix = Arrays.copyOf(contact.publicKey(), 6);
            if (listener != null) {
                listener.handshake();
                listener.raw.clear();
            }

            // 1. one message, 11 characters: size on air, est_timeout against the real ACK time
            Response.Sent sent = s.sendText(prefix, 0, FIRST);
            Response.SendConfirmed ok = s.confirmed(sent.expectedAck(), sent.timeoutMillis() + 10_000);
            System.out.println("message 1: " + (sent.flood() ? "flood" : "direct") + ", est_timeout "
                    + sent.timeoutMillis() + " ms, " + (ok == null ? "no ACK" : "ACK after " + ok.roundTripMillis()
                    + " ms"));
            if (listener != null) {
                System.out.println("listener heard packets of " + listener.packetSizes() + " bytes");
            }

            // 2. attempts 0 and 1 of one message, back to back: which ACKs does the radio confirm?
            Response.Sent a0 = s.sendText(prefix, 0, SECOND);
            Response.Sent a1 = s.sendText(prefix, 1, SECOND);
            long wait = Math.max(a0.timeoutMillis(), a1.timeoutMillis()) + 10_000;
            List<Long> confirmed = s.allConfirmed(wait);
            System.out.println("message 2: ACK of attempt 0 " + (confirmed.contains(a0.expectedAck()) ? "" : "not ")
                    + "confirmed, ACK of attempt 1 " + (confirmed.contains(a1.expectedAck()) ? "" : "not ")
                    + "confirmed");
            assertTrue(ok != null || !confirmed.isEmpty(), "no ACK at all: is the contact in range?");
        }
    }

    private static String required(String property) {
        String v = System.getProperty(property);
        assumeTrue(v != null && !v.isBlank(), "needs -P" + property + "=...");
        return v;
    }

    /** One radio over Bluetooth, driven frame by frame. */
    private static final class Session implements AutoCloseable {
        final BlockingQueue<Response> responses = new LinkedBlockingQueue<>();
        final List<byte[]> raw = java.util.Collections.synchronizedList(new ArrayList<>());
        final BlePeripheral device;
        final BleRadioLink link;
        int firmwareVersion;

        private Session(BlePeripheral device) {
            this.device = device;
            this.link = new BleRadioLink(device);
        }

        static Session open(String name) throws Exception {
            BlePeripheral d = RadioScanner.scan(5_000, true).stream().filter(p -> p.name().equals(name)).findFirst()
                    .orElseThrow(() -> new AssertionError("radio not found: is it on, near, and free of the phone?"));
            Session s = new Session(d);
            BlockingQueue<String> state = new LinkedBlockingQueue<>();
            s.link.open(new RadioLink.Events() {
                @Override
                public void opened() {
                    state.add("opened");
                }

                @Override
                public void failed(RadioLink.Failure reason) {
                    state.add("failed");
                }

                @Override
                public void frame(byte[] frame) {
                    if (frame.length > 0 && (frame[0] & 0xff) == LOG_RX_DATA) {
                        s.raw.add(frame);
                        return;
                    }
                    try {
                        s.responses.add(CompanionCodec.decode(frame));
                    } catch (Exception e) {
                        // a frame this client does not read
                    }
                }

                @Override
                public void closed() {
                    state.add("closed");
                }
            });
            assertTrue("opened".equals(state.poll(20, TimeUnit.SECONDS)), "could not connect");
            return s;
        }

        /** DEVICE_QUERY, APP_START, GET_CONTACTS: nothing on air. */
        List<Response.ContactInfo> handshake() throws Exception {
            send(new Command.DeviceQuery(3));
            firmwareVersion = ((Response.DeviceInfo) next(r -> r instanceof Response.DeviceInfo, 5_000))
                    .firmwareVersion();
            send(new Command.AppStart("MeshCoreChess"));
            next(r -> r instanceof Response.SelfInfo, 5_000);
            send(new Command.GetContacts());
            List<Response.ContactInfo> contacts = new ArrayList<>();
            while (true) {
                Response r = next(x -> x instanceof Response.ContactInfo || x instanceof Response.EndOfContacts,
                        10_000);
                if (r instanceof Response.ContactInfo c) {
                    contacts.add(c);
                } else {
                    return contacts;
                }
            }
        }

        Response.Sent sendText(byte[] prefix, int attempt, String text) throws Exception {
            send(new Command.SendText(prefix, 0, attempt, System.currentTimeMillis() / 1000 + attempt, text));
            Response r = next(x -> x instanceof Response.Sent || x instanceof Response.Error, 5_000);
            assertTrue(r instanceof Response.Sent, "the radio refused to send: " + r);
            return (Response.Sent) r;
        }

        Response.SendConfirmed confirmed(long ack, long millis) throws Exception {
            Response r = next(x -> x instanceof Response.SendConfirmed c && c.ack() == ack, millis);
            return (Response.SendConfirmed) r;
        }

        List<Long> allConfirmed(long millis) throws Exception {
            List<Long> acks = new ArrayList<>();
            long end = System.currentTimeMillis() + millis;
            while (System.currentTimeMillis() < end) {
                Response r = responses.poll(Math.max(1, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
                if (r instanceof Response.SendConfirmed c) {
                    acks.add(c.ack());
                }
            }
            return acks;
        }

        List<Integer> packetSizes() {
            synchronized (raw) {
                return raw.stream().map(f -> f.length - 3).toList();
            }
        }

        private void send(Command c) {
            link.send(CompanionCodec.encode(c));
        }

        private Response next(Predicate<Response> wanted, long millis) throws Exception {
            long end = System.currentTimeMillis() + millis;
            while (System.currentTimeMillis() < end) {
                Response r = responses.poll(Math.max(1, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
                if (r != null && wanted.test(r)) {
                    return r;
                }
            }
            return null;
        }

        @Override
        public void close() {
            device.disconnect();
        }
    }
}
