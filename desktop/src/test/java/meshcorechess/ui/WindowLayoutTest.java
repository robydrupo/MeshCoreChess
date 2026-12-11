package meshcorechess.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.Random;

import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;

/**
 * The window at the size it opens at (MES-27): an invitation's Decline button can be seen and clicked, and chat and
 * notices show a few lines. Headless: the panel is laid out at its preferred size before the radio connects, which
 * is what the window packs to (the app connects after opening it) and keeps.
 */
class WindowLayoutTest {

    /** A small laptop screen is 768 px high; the title bar and the menu bar take some of it. */
    private static final int MAX_HEIGHT = 700;

    private final VirtualScheduler scheduler = new VirtualScheduler(1_767_225_600_000L);
    private final SimulatedMesh mesh = new SimulatedMesh();
    private GamePanel rocca;
    private GamePanel colle;

    @Test
    void anInvitationsDeclineButtonCanBeSeenAndDeclines() {
        rocca = panel("Rocca", "Colle", 1);
        colle = panel("Colle", "Rocca", 2);
        Dimension opening = colle.getPreferredSize(); // packed before connecting, and kept after
        layOut(colle, opening);
        travel();
        rocca.contactPicker().setSelectedItem("Colle");
        rocca.inviteAsWhiteButton().doClick();
        travel();
        layOut(colle, opening);
        assertTrue(visibleLines(colle.chatArea()) >= 3, "chat lines: " + visibleLines(colle.chatArea()));
        assertTrue(visibleLines(colle.noticesArea()) >= 3, "notice lines: " + visibleLines(colle.noticesArea()));

        assertWhollyInside(colle.acceptButton("Rocca"), colle);
        assertWhollyInside(colle.declineButton("Rocca"), colle);

        colle.declineButton("Rocca").doClick();
        travel();
        assertTrue(rocca.client().notices().stream().anyMatch(n -> n.contains("Declined")),
                rocca.client().notices().toString());
        assertTrue(colle.client().invites().isEmpty(), "the invitation is gone");
    }

    @Test
    void chatAndNoticesShowAFewLinesAtTheOpeningSize() {
        rocca = panel("Rocca", "Colle", 1);
        Dimension opening = rocca.getPreferredSize();
        layOut(rocca, opening);
        travel();
        layOut(rocca, opening);
        assertTrue(visibleLines(rocca.chatArea()) >= 3, "chat lines: " + visibleLines(rocca.chatArea()));
        assertTrue(visibleLines(rocca.noticesArea()) >= 3, "notice lines: " + visibleLines(rocca.noticesArea()));
    }

    @Test
    void theWindowFitsASmallLaptopScreen() {
        rocca = panel("Rocca", "Colle", 1);
        travel();
        Dimension d = rocca.getPreferredSize();
        assertTrue(d.height <= MAX_HEIGHT, "height " + d.height);
    }

    private static void assertWhollyInside(Component c, Container panel) {
        assertTrue(c.isVisible(), "hidden");
        Rectangle r = SwingUtilities.convertRectangle(c.getParent(), c.getBounds(), panel);
        assertFalse(r.isEmpty(), "no room: " + r);
        assertTrue(new Rectangle(panel.getSize()).contains(r), r + " outside the window " + panel.getSize());
        for (Container p = c.getParent(); p != panel; p = p.getParent()) {
            Rectangle inParent = SwingUtilities.convertRectangle(c.getParent(), c.getBounds(), p);
            assertTrue(new Rectangle(p.getSize()).contains(inParent), "cut off by its container: " + inParent
                    + " in " + p.getSize());
        }
        Dimension wanted = c.getPreferredSize();
        assertTrue(c.getWidth() >= wanted.width && c.getHeight() >= wanted.height,
                "squeezed: " + c.getSize() + ", needs " + wanted);
    }

    /** How many lines of text the area's scroll pane shows. */
    private static int visibleLines(JTextArea area) {
        int line = area.getFontMetrics(area.getFont()).getHeight();
        return area.getParent().getHeight() / line; // the scroll pane's viewport
    }

    /**
     * What the window does at a size: pack() at opening, then again after a change (an invitation shown). Headless,
     * validate() does nothing, so every container forgets its cached sizes (as a change does on screen) and is laid
     * out, parents first.
     */
    private static void layOut(GamePanel panel, Dimension size) {
        forget(panel);
        panel.setSize(size);
        layOutTree(panel);
    }

    private static void forget(Container c) {
        c.invalidate();
        for (Component child : c.getComponents()) {
            if (child instanceof Container k) {
                forget(k);
            }
        }
    }

    private static void layOutTree(Container c) {
        c.doLayout();
        for (Component child : c.getComponents()) {
            if (child instanceof Container k) {
                layOutTree(k);
            }
        }
    }

    private GamePanel panel(String name, String other, long seed) {
        FakeRadio radio = new FakeRadio(name, scheduler, mesh);
        radio.addNeighbour(other);
        Client c = new Client(radio.link(), scheduler, new Random(seed));
        c.connect();
        return new GamePanel(c);
    }

    private void travel() {
        scheduler.advance(10_000);
        if (rocca != null) {
            rocca.refresh();
        }
        if (colle != null) {
            colle.refresh();
        }
    }
}
