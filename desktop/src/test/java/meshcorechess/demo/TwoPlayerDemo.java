package meshcorechess.demo;

import java.awt.GridLayout;
import java.util.Random;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;

import meshcorechess.client.Client;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.MemoryGameStore;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;
import meshcorechess.ui.ChessWindow;

/**
 * {@code ./gradlew demo}: two players, Rocca and Colle, each with a client on a fake radio in one simulated mesh,
 * in two windows. Nothing goes near a real radio. The fakes' clock follows real time; the control window moves it
 * on, switches radios off and drops Bluetooth links, to see retries, nudges and reconnecting by hand.
 */
public final class TwoPlayerDemo {

    private static final int TICK_MILLIS = 20;

    private final VirtualScheduler scheduler = new VirtualScheduler(System.currentTimeMillis());
    private final SimulatedMesh mesh = new SimulatedMesh();
    private final JLabel clock = new JLabel();
    /** How far the fakes' clock is ahead of real time (fast-forward). */
    private long ahead;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new TwoPlayerDemo().start());
    }

    private void start() {
        FakeRadio rocca = radio("Rocca", "Colle");
        FakeRadio colle = radio("Colle", "Rocca");
        ChessWindow roccaWindow = window(rocca, 1);
        ChessWindow colleWindow = window(colle, 2);
        roccaWindow.setLocation(20, 20);
        colleWindow.setLocation(roccaWindow.getX() + roccaWindow.getWidth() + 10, 20);
        JFrame controls = controls(rocca, colle);
        controls.setLocation(20, roccaWindow.getY() + roccaWindow.getHeight() + 10);
        roccaWindow.setVisible(true);
        colleWindow.setVisible(true);
        controls.setVisible(true);
        new Timer(TICK_MILLIS, e -> tick()).start();
    }

    private FakeRadio radio(String name, String other) {
        FakeRadio r = new FakeRadio(name, scheduler, mesh);
        r.addNeighbour(other);
        return r;
    }

    private ChessWindow window(FakeRadio radio, long seed) {
        Client c = new Client(radio.link(), scheduler, new Random(seed), new MemoryGameStore(), line -> { });
        c.connect();
        ChessWindow w = new ChessWindow(c, "MeshCore Chess demo: " + radio.name());
        w.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        return w;
    }

    /** The fakes' clock follows real time, plus any fast-forward. */
    private void tick() {
        long target = System.currentTimeMillis() + ahead;
        if (target > scheduler.nowMillis()) {
            scheduler.advance(target - scheduler.nowMillis());
        }
        clock.setText("Clock: " + java.time.Instant.ofEpochMilli(scheduler.nowMillis()).toString().substring(11, 19)
                + (ahead == 0 ? "" : "  (+" + ahead / 60_000 + " min)"));
    }

    private JFrame controls(FakeRadio rocca, FakeRadio colle) {
        JFrame f = new JFrame("Demo controls (fake radios only)");
        JPanel p = new JPanel(new GridLayout(0, 5, 6, 6));
        p.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        p.add(clock);
        p.add(button("+1 minute", () -> forward(60_000)));
        p.add(button("+10 minutes", () -> forward(10 * 60_000)));
        p.add(button("+1 hour", () -> forward(3_600_000)));
        p.add(new JLabel());
        for (FakeRadio r : new FakeRadio[] {rocca, colle}) {
            p.add(new JLabel(r.name() + "'s radio:"));
            JToggleButton off = new JToggleButton("Switch off");
            off.addActionListener(e -> {
                if (off.isSelected()) {
                    mesh.remove(r.name());
                    off.setText("Switch on");
                } else {
                    mesh.restore(r.name());
                    off.setText("Switch off");
                }
            });
            p.add(off);
            p.add(button("Drop Bluetooth", r::dropLink));
            p.add(button("Restart radio", r::restart));
            String other = r == rocca ? colle.name() : rocca.name();
            p.add(button("Hear " + other + "'s advert", () -> r.hearAdvertFrom(other)));
        }
        f.setContentPane(p);
        f.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        f.pack();
        return f;
    }

    private void forward(long millis) {
        ahead += millis;
        tick();
    }

    private static JButton button(String text, Runnable action) {
        JButton b = new JButton(text);
        b.addActionListener(e -> action.run());
        return b;
    }
}
