package meshcorechess.ble;

import java.util.List;
import java.util.function.Consumer;

/**
 * The few things the radio link needs from a Bluetooth LE device. {@link SimpleBlePeripheral} is the real one; tests
 * use a fake. Methods block and may throw a RuntimeException when the device is gone.
 */
public interface BlePeripheral {

    /** The advertised name (a radio's own name: kept in memory only, never logged). */
    String name();

    void connect();

    void disconnect();

    /** The UUIDs of the services the connected device offers. */
    List<String> serviceUuids();

    void subscribe(String service, String characteristic, Consumer<byte[]> onData);

    /** A write with response (the radio's RX characteristic accepts only that: SerialBLEInterface.cpp:49). */
    void write(String service, String characteristic, byte[] data);

    /** Called when the connection drops. */
    void onDisconnected(Runnable listener);
}
