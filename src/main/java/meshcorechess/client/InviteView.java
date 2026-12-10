package meshcorechess.client;

import meshcorechess.game.GameMessage.Colour;

/** An invite the player has received and not answered yet. */
public record InviteView(String from, Colour yourColour) {
}
