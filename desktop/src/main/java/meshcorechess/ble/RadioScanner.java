package meshcorechess.ble;

import java.util.List;

import org.simplejavable.Adapter;
import org.simplejavable.Peripheral;

/**
 * Looks for radios nearby with SimpleJavaBLE. Scanning only listens; {@link Radios} decides what is shown.
 */
public final class RadioScanner {

    private RadioScanner() {
    }

    /** Whether there is a Bluetooth adapter and it is on. */
    public static boolean bluetoothOn() {
        return Adapter.isBluetoothEnabled() && !Adapter.getAdapters().isEmpty();
    }

    /** Devices heard in {@code millis}, as {@link Radios#shown} lists them. Blocks. */
    public static List<BlePeripheral> scan(int millis, boolean all) throws Exception {
        Adapter adapter = Adapter.getAdapters().get(0);
        adapter.scanFor(millis);
        List<Radios.Heard<Peripheral>> heard = adapter.scanGetResults().stream()
                .map(p -> new Radios.Heard<>(p, p.getIdentifier(), p.getRssi(), p.isConnectable()))
                .toList();
        return Radios.shown(heard, all).stream()
                .map(p -> (BlePeripheral) new SimpleBlePeripheral(p))
                .toList();
    }
}
