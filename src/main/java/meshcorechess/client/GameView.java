package meshcorechess.client;

import meshcorechess.game.GameMessage.Colour;

/** A game as the player sees it. */
public record GameView(String opponent, Colour yourColour, boolean yourTurn) {
}
