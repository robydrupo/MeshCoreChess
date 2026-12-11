package meshcorechess.ble;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import meshcorechess.link.RadioLink;

/**
 * The link to a companion radio over Bluetooth LE: the Nordic UART service, the app writes RX, the radio notifies
 * TX, one frame per value (knowledge/companion-protocol.md). Bluetooth calls block, so they run one at a time on the
 * link's own thread, in order; events may come from any thread (the client moves them to its scheduler).
 */
public final class BleRadioLink implements RadioLink {

    static final String NUS = "6e400001-b5a3-f393-e0a9-e50e24dcca9e";
    static final String RX = "6e400002-b5a3-f393-e0a9-e50e24dcca9e";
    static final String TX = "6e400003-b5a3-f393-e0a9-e50e24dcca9e";

    private final BlePeripheral peripheral;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "radio-bluetooth");
        t.setDaemon(true);
        return t;
    });
    /** The events of the open connection, or null: a drop is reported once, and only after it opened. */
    private volatile Events open;

    public BleRadioLink(BlePeripheral peripheral) {
        this.peripheral = peripheral;
    }

    @Override
    public void open(Events events) {
        worker.execute(() -> {
            open = null;
            peripheral.onDisconnected(this::dropped);
            try {
                peripheral.connect();
                boolean uart = peripheral.serviceUuids().stream()
                        .anyMatch(u -> u.toLowerCase(Locale.ROOT).equals(NUS));
                if (!uart) {
                    peripheral.disconnect();
                    events.failed(Failure.NOT_FOUND); // not a companion radio
                    return;
                }
                peripheral.subscribe(NUS, TX, events::frame);
                open = events;
                events.opened();
            } catch (RuntimeException e) {
                events.failed(Failure.NOT_FOUND);
            }
        });
    }

    private void dropped() {
        Events was = open;
        open = null;
        if (was != null) {
            was.closed();
        }
    }

    @Override
    public void send(byte[] frame) {
        byte[] copy = frame.clone();
        worker.execute(() -> {
            if (open == null) {
                return; // not connected: the frame is lost, as on a dropped link
            }
            try {
                peripheral.write(NUS, RX, copy);
            } catch (RuntimeException e) {
                // the device is gone: its disconnection event follows
            }
        });
    }
}
