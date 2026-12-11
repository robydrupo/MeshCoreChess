package meshcorechess.ui;

import javax.swing.JFrame;
import javax.swing.Timer;
import javax.swing.WindowConstants;

import meshcorechess.client.Client;

/** The client's window: the game panel, refreshed 5 times a second. */
public final class ChessWindow extends JFrame {

    static final int REFRESH_MILLIS = 200;

    private final GamePanel panel;
    private final Timer refresh;

    public ChessWindow(Client client, String title) {
        super(title);
        panel = new GamePanel(client);
        setContentPane(panel);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        pack();
        refresh = new Timer(REFRESH_MILLIS, e -> panel.refresh());
        refresh.start();
    }

    GamePanel panel() {
        return panel;
    }

    @Override
    public void dispose() {
        refresh.stop();
        super.dispose();
    }
}
