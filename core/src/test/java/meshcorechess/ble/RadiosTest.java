package meshcorechess.ble;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/** Which devices a scan shows, and when the app connects without asking (MES-24, as the desktop did since MES-2). */
class RadiosTest {

    private final List<Radios.Heard<String>> heard = List.of(
            new Radios.Heard<>("a", "MeshCore-Colle", -80, true),
            new Radios.Heard<>("b", "Headphones", -40, true),
            new Radios.Heard<>("c", "MeshCore-Rocca", -60, true),
            new Radios.Heard<>("d", "MeshCore-Asleep", -50, false),
            new Radios.Heard<>("e", "", -30, true),
            new Radios.Heard<>("f", null, -35, true));

    @Test
    void onlyConnectableMeshCoreRadiosStrongestFirst() {
        assertEquals(List.of("c", "a"), Radios.shown(heard, false));
    }

    @Test
    void allDevicesShowsEveryConnectableNamedOneStrongestFirst() {
        assertEquals(List.of("b", "c", "a"), Radios.shown(heard, true));
    }

    @Test
    void theFirstScanConnectsAtOnceToASingleRadio() {
        assertTrue(Radios.connectAtOnce(1, true, false));
    }

    @Test
    void otherwiseThePlayerPicks() {
        assertFalse(Radios.connectAtOnce(2, true, false));
        assertFalse(Radios.connectAtOnce(0, true, false));
        assertFalse(Radios.connectAtOnce(1, false, false)); // scanned again: the player is choosing
        assertFalse(Radios.connectAtOnce(1, true, true)); // all devices: the player is choosing
    }
}
