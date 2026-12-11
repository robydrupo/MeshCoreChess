package meshcorechess.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.GraphicsEnvironment;
import java.util.Random;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;

/** The window can be built (skipped without a display). It is never shown, so test runs open no windows. */
class ChessWindowSmokeTest {

    @Test
    void theWindowIsBuilt() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "no display");
        SwingUtilities.invokeAndWait(() -> {
            VirtualScheduler scheduler = new VirtualScheduler(1_767_225_600_000L);
            FakeRadio radio = new FakeRadio("Rocca", scheduler, new SimulatedMesh());
            ChessWindow w = new ChessWindow(new Client(radio.link(), scheduler, new Random(1)), "MeshCore Chess");
            try {
                assertTrue(w.getWidth() > 400 && w.getHeight() > 400, "laid out: " + w.getSize());
                assertTrue(w.panel().isAncestorOf(w.panel().resignButton()));
            } finally {
                w.dispose();
            }
        });
    }
}
