package meshcorechess;


import javax.swing.SwingUtilities;

import meshcorechess.app.App;

/** The client: find the radio over Bluetooth, then the game window. */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(App::start);
    }
}
