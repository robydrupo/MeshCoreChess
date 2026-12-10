package meshcorechess.app;

import java.nio.file.Path;
import java.security.SecureRandom;

import javax.swing.WindowConstants;

import meshcorechess.ble.BlePeripheral;
import meshcorechess.ble.BleRadioLink;
import meshcorechess.client.Client;
import meshcorechess.store.FileGameStore;
import meshcorechess.ui.ChessWindow;
import meshcorechess.ui.SwingScheduler;

/** Wires the real app: the radio chooser, then a client on Bluetooth with files in the app folder. */
public final class App {

    /** The log is capped at 1 MB, with one older copy (MES-18). */
    static final long LOG_MAX_BYTES = 1_000_000;

    private App() {
    }

    /** The version from the jar's manifest ("dev" when run from the build folders). */
    static String version() {
        String v = App.class.getPackage().getImplementationVersion();
        return v == null ? "dev" : v;
    }

    /** Help: Show log opens the folder holding client.log, so a player can attach it to a problem report. */
    private static javax.swing.JMenuBar helpMenu(java.awt.Component parent, Path folder) {
        javax.swing.JMenu help = new javax.swing.JMenu("Help");
        javax.swing.JMenuItem show = new javax.swing.JMenuItem("Show log");
        show.addActionListener(e -> {
            try {
                java.nio.file.Files.createDirectories(folder);
                java.awt.Desktop.getDesktop().open(folder.toFile());
            } catch (Exception ex) {
                javax.swing.JOptionPane.showMessageDialog(parent, "The log is client.log in\n" + folder,
                        "Show log", javax.swing.JOptionPane.INFORMATION_MESSAGE);
            }
        });
        help.add(show);
        javax.swing.JMenuBar bar = new javax.swing.JMenuBar();
        bar.add(help);
        return bar;
    }

    /** On the Swing thread. */
    public static void start() {
        new RadioChooser(App::play).show();
    }

    private static void play(BlePeripheral radio) {
        Path folder = AppFolder.forThisSystem();
        FileLog log = new FileLog(folder.resolve("client.log"), LOG_MAX_BYTES);
        log.line(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
                .format(java.time.LocalDateTime.now()) + " APP    MeshCore Chess " + version() + " on "
                + System.getProperty("os.name") + " " + System.getProperty("os.version") + " "
                + System.getProperty("os.arch") + ", Java " + System.getProperty("java.version"));
        Client client = new Client(new BleRadioLink(radio), new SwingScheduler(), new SecureRandom(),
                new FileGameStore(folder.resolve("games")), log);
        ChessWindow window = new ChessWindow(client, "MeshCore Chess");
        window.setJMenuBar(helpMenu(window, folder));
        AppIcon.applyTo(window);
        window.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        window.setLocationRelativeTo(null);
        window.setVisible(true);
        client.connect();
    }
}
