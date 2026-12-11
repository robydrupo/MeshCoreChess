package meshcorechess.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

import meshcorechess.client.Client;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.SimulatedMesh;
import meshcorechess.fake.VirtualScheduler;

/**
 * Done when (MES-17): two clients on two fake radios play a whole game through the window. The game panels need no
 * screen, so this runs headless; it only clicks what a player would click.
 */
class PlayThroughTheWindowTest {

    private final VirtualScheduler scheduler = new VirtualScheduler(1_767_225_600_000L);
    private final SimulatedMesh mesh = new SimulatedMesh();
    private GamePanel rocca;
    private GamePanel colle;

    @Test
    void aWholeGameIsPlayedByClickingSquares() {
        rocca = panel("Rocca", "Colle", 1);
        colle = panel("Colle", "Rocca", 2);
        travel();
        assertTrue(rocca.statusText().contains("Connected"), rocca.statusText());

        rocca.contactPicker().setSelectedItem("Colle");
        rocca.inviteAsWhiteButton().doClick();
        travel();
        colle.acceptButton("Rocca").doClick();
        travel();
        assertTrue(rocca.gameText().contains("Your move"), rocca.gameText());
        assertTrue(colle.gameText().contains("Rocca to move"), colle.gameText());

        click(rocca, "f2", "f3");
        assertTrue(rocca.gameText().contains("Your last move: Delivered"), rocca.gameText());
        click(colle, "e7", "e5");
        assertTrue(rocca.gameText().contains("Your move"), rocca.gameText());
        click(rocca, "g2", "g4");
        assertFalse(rocca.resignButton().isEnabled() && rocca.retryButton().isEnabled(), "no Retry while delivered");
        click(colle, "d8", "h4");

        assertTrue(rocca.gameText().contains("Checkmate, Black wins"), rocca.gameText());
        assertTrue(colle.gameText().contains("Checkmate, Black wins"), colle.gameText());
        assertEquals(rocca.client().position("Colle"), colle.client().position("Rocca"));
        assertFalse(rocca.resignButton().isEnabled(), "the game is over");
    }

    /** MES-20: after the game, Close game clears the board; then a rematch starts from the invite buttons. */
    @Test
    void aFinishedGameIsClosedAndARematchStarts() {
        rocca = panel("Rocca", "Colle", 1);
        colle = panel("Colle", "Rocca", 2);
        travel();
        rocca.contactPicker().setSelectedItem("Colle");
        rocca.inviteAsWhiteButton().doClick();
        travel();
        colle.acceptButton("Rocca").doClick();
        travel();
        assertFalse(rocca.closeGameButton().isEnabled(), "not while the game runs");
        click(rocca, "f2", "f3");
        click(colle, "e7", "e5");
        click(rocca, "g2", "g4");
        click(colle, "d8", "h4");

        assertTrue(rocca.closeGameButton().isEnabled(), "the game is over");
        rocca.closeGameButton().doClick();
        travel();
        assertFalse(rocca.gameText().contains("Checkmate"), rocca.gameText());
        assertTrue(colle.gameText().contains("Checkmate"), "Colle keeps theirs");

        rocca.inviteAsWhiteButton().doClick();
        travel();
        colle.acceptButton("Rocca").doClick();
        travel();
        assertTrue(rocca.gameText().contains("Your move"), rocca.gameText());
        assertTrue(colle.gameText().contains("Rocca to move"), colle.gameText());
    }

    private void click(GamePanel p, String from, String to) {
        p.clickSquare(square(from));
        p.clickSquare(square(to));
        travel();
    }

    private static int square(String s) {
        return (s.charAt(1) - '1') * 8 + (s.charAt(0) - 'a');
    }

    private GamePanel panel(String name, String other, long seed) {
        FakeRadio radio = new FakeRadio(name, scheduler, mesh);
        radio.addNeighbour(other);
        Client c = new Client(radio.link(), scheduler, new Random(seed));
        c.connect();
        return new GamePanel(c);
    }

    /** Messages travel; then both windows read the clients' state, as their refresh timer does. */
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
