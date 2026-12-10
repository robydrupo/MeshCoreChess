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

    /** On the Swing thread. */
    public static void start() {
        new RadioChooser(App::play).show();
    }

    private static void play(BlePeripheral radio) {
        Path folder = AppFolder.forThisSystem();
        Client client = new Client(new BleRadioLink(radio), new SwingScheduler(), new SecureRandom(),
                new FileGameStore(folder.resolve("games")), new FileLog(folder.resolve("client.log"), LOG_MAX_BYTES));
        ChessWindow window = new ChessWindow(client, "MeshCore Chess");
        window.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        window.setLocationRelativeTo(null);
        window.setVisible(true);
        client.connect();
    }
}
