package meshcorechess.ble;

import java.util.List;
import java.util.function.Consumer;

import org.simplejavable.BluetoothUUID;
import org.simplejavable.Peripheral;
import org.simplejavable.Service;

/** A Bluetooth LE device through SimpleJavaBLE 1.4.0 (the only class that uses the library, with RadioScanner). */
final class SimpleBlePeripheral implements BlePeripheral {

    private final Peripheral p;

    SimpleBlePeripheral(Peripheral p) {
        this.p = p;
    }

    @Override
    public String name() {
        return p.getIdentifier();
    }

    @Override
    public void connect() {
        p.connect();
    }

    @Override
    public void disconnect() {
        p.disconnect();
    }

    @Override
    public List<String> serviceUuids() {
        return p.services().stream().map(Service::uuid).toList();
    }

    @Override
    public void subscribe(String service, String characteristic, Consumer<byte[]> onData) {
        p.notify(new BluetoothUUID(service), new BluetoothUUID(characteristic), onData::accept);
    }

    @Override
    public void write(String service, String characteristic, byte[] data) {
        p.writeRequest(new BluetoothUUID(service), new BluetoothUUID(characteristic), data);
    }

    @Override
    public void onDisconnected(Runnable listener) {
        p.setEventListener(new Peripheral.EventListener() {
            @Override
            public void onDisconnected() {
                listener.run();
            }
        });
    }
}
