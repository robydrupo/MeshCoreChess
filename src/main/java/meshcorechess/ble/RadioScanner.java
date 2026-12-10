package meshcorechess.ble;

import java.util.Comparator;
import java.util.List;

import org.simplejavable.Adapter;
import org.simplejavable.Peripheral;

/**
 * Looks for radios nearby. Scanning only listens. A companion radio advertises "MeshCore-" and its node name, unless
 * its owner set another Bluetooth name (examples/companion_radio/main.cpp:213-219, MyMesh.h:65-67 at 0ec90837).
 */
public final class RadioScanner {

    static final String NAME_PREFIX = "MeshCore-";

    private RadioScanner() {
    }

    /** Whether there is a Bluetooth adapter and it is on. */
    public static boolean bluetoothOn() {
        return Adapter.isBluetoothEnabled() && !Adapter.getAdapters().isEmpty();
    }

    /** Devices heard in {@code millis}, strongest first: only "MeshCore-…" ones unless {@code all}. Blocks. */
    public static List<BlePeripheral> scan(int millis, boolean all) throws Exception {
        Adapter adapter = Adapter.getAdapters().get(0);
        adapter.scanFor(millis);
        return adapter.scanGetResults().stream()
                .filter(Peripheral::isConnectable)
                .filter(p -> all ? !p.getIdentifier().isBlank() : p.getIdentifier().startsWith(NAME_PREFIX))
                .sorted(Comparator.comparingInt(Peripheral::getRssi).reversed())
                .map(p -> (BlePeripheral) new SimpleBlePeripheral(p))
                .toList();
    }
}
