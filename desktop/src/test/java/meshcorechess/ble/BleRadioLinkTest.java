package meshcorechess.ble;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import meshcorechess.link.RadioLink;

/**
 * The Bluetooth link on a fake device: Nordic UART service 6E400001, the app writes RX 6E400002, the radio notifies
 * TX 6E400003; one frame is one value (knowledge/companion-protocol.md).
 */
class BleRadioLinkTest {

    static final String NUS = "6e400001-b5a3-f393-e0a9-e50e24dcca9e";
    static final String RX = "6e400002-b5a3-f393-e0a9-e50e24dcca9e";
    static final String TX = "6e400003-b5a3-f393-e0a9-e50e24dcca9e";

    private final BlockingQueue<String> events = new LinkedBlockingQueue<>();

    @Test
    void opensWhenConnectedAndSubscribedThenFramesGoBothWays() throws Exception {
        FakeDevice d = new FakeDevice(List.of(NUS.toUpperCase()));
        BleRadioLink link = new BleRadioLink(d);
        link.open(listener());
        assertEquals("opened", next());
        assertEquals(List.of("connect", "subscribe " + NUS + " " + TX), d.calls.subList(0, 2));
        d.notify.accept(new byte[] {0x05, 0x01});
        assertEquals("frame 0501", next());
        link.send(new byte[] {0x16, 0x03});
        link.send(new byte[] {0x01});
        waitFor(() -> d.calls.size() >= 4);
        assertEquals(List.of("write " + NUS + " " + RX + " 1603", "write " + NUS + " " + RX + " 01"),
                d.calls.subList(2, 4), "in order, with response");
    }

    @Test
    void aDeviceWithoutTheUartServiceIsNotARadio() throws Exception {
        FakeDevice d = new FakeDevice(List.of("0000180f-0000-1000-8000-00805f9b34fb"));
        new BleRadioLink(d).open(listener());
        assertEquals("failed NOT_FOUND", next());
        assertTrue(d.calls.contains("disconnect"));
    }

    @Test
    void aConnectionThatFailsIsReportedOnce() throws Exception {
        FakeDevice d = new FakeDevice(List.of(NUS));
        d.failConnect = true;
        new BleRadioLink(d).open(listener());
        assertEquals("failed NOT_FOUND", next());
        d.dropped.run(); // the library may also report the drop: not a second event
        assertEquals(null, events.poll(200, TimeUnit.MILLISECONDS));
    }

    @Test
    void aDropAfterOpeningIsClosedOnceAndTheLinkCanOpenAgain() throws Exception {
        FakeDevice d = new FakeDevice(List.of(NUS));
        BleRadioLink link = new BleRadioLink(d);
        link.open(listener());
        assertEquals("opened", next());
        d.dropped.run();
        d.dropped.run();
        assertEquals("closed", next());
        assertEquals(null, events.poll(200, TimeUnit.MILLISECONDS), "once");
        link.open(listener());
        assertEquals("opened", next());
    }

    private RadioLink.Events listener() {
        return new RadioLink.Events() {
            @Override
            public void opened() {
                events.add("opened");
            }

            @Override
            public void failed(RadioLink.Failure reason) {
                events.add("failed " + reason);
            }

            @Override
            public void frame(byte[] frame) {
                events.add("frame " + HexFormat.of().formatHex(frame));
            }

            @Override
            public void closed() {
                events.add("closed");
            }
        };
    }

    private String next() throws InterruptedException {
        return events.poll(5, TimeUnit.SECONDS);
    }

    private static void waitFor(java.util.function.BooleanSupplier c) throws InterruptedException {
        long end = System.currentTimeMillis() + 5_000;
        while (!c.getAsBoolean() && System.currentTimeMillis() < end) {
            Thread.sleep(5);
        }
    }

    /** A device that records what the link does to it. */
    static final class FakeDevice implements BlePeripheral {
        final List<String> calls = new CopyOnWriteArrayList<>();
        final List<String> services;
        boolean failConnect;
        volatile Consumer<byte[]> notify;
        volatile Runnable dropped = () -> { };

        FakeDevice(List<String> services) {
            this.services = services;
        }

        @Override
        public String name() {
            return "MeshCore-Rocca";
        }

        @Override
        public void connect() {
            calls.add("connect");
            if (failConnect) {
                dropped.run();
                throw new IllegalStateException("not reachable");
            }
        }

        @Override
        public void disconnect() {
            calls.add("disconnect");
        }

        @Override
        public List<String> serviceUuids() {
            return services;
        }

        @Override
        public void subscribe(String service, String characteristic, Consumer<byte[]> onData) {
            calls.add("subscribe " + service + " " + characteristic);
            notify = onData;
        }

        @Override
        public void write(String service, String characteristic, byte[] data) {
            calls.add("write " + service + " " + characteristic + " " + HexFormat.of().formatHex(data));
        }

        @Override
        public void onDisconnected(Runnable listener) {
            dropped = listener;
        }
    }
}
