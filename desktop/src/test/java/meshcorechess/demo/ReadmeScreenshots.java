package meshcorechess.demo;

import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Random;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

import meshcorechess.client.Client;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.MemoryGameStore;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;
import meshcorechess.game.GameMessage.Colour;
import meshcorechess.ui.ChessWindow;
import meshcorechess.ui.GamePanel;

/**
 * {@code ./gradlew screenshots}: the pictures in the README. Rocca and Colle (fictional) play a short game on fake
 * radios, as in {@link TwoPlayerDemo}, and their windows are saved as PNGs in the folder given as the argument.
 * Nothing goes near a real radio. Run it again after a visible change to the window.
 */
public final class ReadmeScreenshots {

    /** Pictures at twice the window's size, sharp on high-resolution screens. */
    private static final int SCALE = 2;
    private static final int EXTRA_WIDTH = 60;
    private static final int EXTRA_HEIGHT = 220;

    private final VirtualScheduler scheduler = new VirtualScheduler(1_800_000_000_000L);
    private final SimulatedMesh mesh = new SimulatedMesh();
    private final File folder;

    private ReadmeScreenshots(File folder) {
        this.folder = folder;
    }

    public static void main(String[] args) throws Exception {
        File folder = new File(args.length > 0 ? args[0] : "docs/screenshots");
        folder.mkdirs();
        int status = 0;
        try {
            SwingUtilities.invokeAndWait(() -> new ReadmeScreenshots(folder).run());
        } catch (java.lang.reflect.InvocationTargetException e) {
            e.getCause().printStackTrace();
            status = 1;
        }
        System.exit(status); // the windows' timers would keep the program alive
    }

    private void run() {
        Client rocca = client("Rocca", "Colle", 1);
        Client colle = client("Colle", "Rocca", 2);
        ChessWindow roccaWindow = new ChessWindow(rocca, "Rocca");
        ChessWindow colleWindow = new ChessWindow(colle, "Colle");
        settle();

        rocca.invite("Colle", Colour.WHITE);
        settle();
        save(colleWindow, "1-invitation.png");

        colle.accept("Rocca");
        settle();
        move(rocca, "Colle", "e2", "e4");
        move(colle, "Rocca", "e7", "e5");
        move(rocca, "Colle", "f1", "c4");
        move(colle, "Rocca", "b8", "c6");
        move(rocca, "Colle", "d1", "h5");
        colle.sendChat("Rocca", "Early queen?");
        settle();
        rocca.sendChat("Colle", "We'll see :)");
        settle();
        save(roccaWindow, "2-game.png");

        move(colle, "Rocca", "g8", "f6");
        move(rocca, "Colle", "h5", "f7");
        save(colleWindow, "3-checkmate.png");

        roccaWindow.dispose();
        colleWindow.dispose();
    }

    private Client client(String name, String other, long seed) {
        FakeRadio radio = new FakeRadio(name, scheduler, mesh);
        radio.addNeighbour(other);
        Client c = new Client(radio.link(), scheduler, new Random(seed), new MemoryGameStore(), line -> { });
        c.connect();
        return c;
    }

    private void move(Client player, String opponent, String from, String to) {
        if (!player.play(opponent, square(from), square(to), (char) 0)) {
            throw new IllegalStateException("move refused: " + from + "-" + to);
        }
        settle();
    }

    private static int square(String name) {
        return (name.charAt(1) - '1') * 8 + (name.charAt(0) - 'a');
    }

    /** Lets the fake mesh deliver everything and the radios acknowledge it: one minute of fake time. */
    private void settle() {
        for (int i = 0; i < 60; i++) {
            scheduler.advance(1_000);
        }
    }

    private void save(ChessWindow window, String name) {
        Container content = window.getContentPane();
        ((GamePanel) content).refresh();
        // At its packed size the side column is squeezed to the board's height; this is the window a player
        // would resize to, with room for the chat and the notices.
        window.pack();
        window.setSize(window.getWidth() + EXTRA_WIDTH, window.getHeight() + EXTRA_HEIGHT);
        window.validate();
        BufferedImage image = new BufferedImage(content.getWidth() * SCALE, content.getHeight() * SCALE,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.scale(SCALE, SCALE);
        content.printAll(g);
        g.dispose();
        try {
            ImageIO.write(image, "png", new File(folder, name));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
