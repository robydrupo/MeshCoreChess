package meshcorechess.ble;

import java.util.Comparator;
import java.util.List;

/**
 * What a Bluetooth scan shows, for every app (MES-24). A companion radio advertises "MeshCore-" and its node name,
 * unless its owner set another Bluetooth name (examples/companion_radio/main.cpp:213-219, MyMesh.h:65-67 at
 * 0ec90837), hence "all devices".
 */
public final class Radios {

    static final String NAME_PREFIX = "MeshCore-";

    /** A device heard in a scan. Its name may be a radio's own name: kept in memory only, never logged. */
    public record Heard<T>(T device, String name, int rssi, boolean connectable) {
    }

    private Radios() {
    }

    /** Connectable devices, strongest first: only "MeshCore-…" ones unless {@code all}, and never nameless ones. */
    public static <T> List<T> shown(List<Heard<T>> heard, boolean all) {
        return heard.stream()
                .filter(Heard::connectable)
                .filter(h -> h.name() != null && !h.name().trim().isEmpty())
                .filter(h -> all || h.name().startsWith(NAME_PREFIX))
                .sorted(Comparator.comparingInt((Heard<T> h) -> h.rssi()).reversed())
                .map(Heard::device)
                .toList();
    }

    /** Whether to connect without asking: one radio found by the first scan, radios only. */
    public static boolean connectAtOnce(int found, boolean firstScan, boolean all) {
        return found == 1 && firstScan && !all;
    }
}
