package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

/** Steps for the radio link (specs/scenarios/connection-lost.feature, MES-14). */
public class LinkSteps {

    private final World world;
    private String lastMoveBefore;

    public LinkSteps(World world) {
        this.world = world;
    }

    /** After 1.e4 e5: Rocca (White) is to move. */
    @Given("{word} and {word} are playing")
    public void playing(String white, String black) {
        PlaySteps play = new PlaySteps(world);
        play.playingGame(white, black, "Kq", white);
        assertTrue(play.play(white, "e2-e4"));
        world.letMessagesTravel();
        assertTrue(play.play(black, "e7-e5"));
        world.letMessagesTravel();
    }

    /** The link drops; the client finds it again by itself (the first attempt is 1 s later, §7.5). */
    @When("{word}'s radio link drops and comes back")
    public void dropsAndComesBack(String who) {
        lastMoveBefore = world.player(who).client().lastMove(opponent(who));
        world.airMark = world.mesh.airLog().size();
        world.player(who).radio().dropLink();
        world.letMessagesTravel();
    }

    /** Same board, connected again with nothing sent on air, and the next move goes through. */
    @Then("{word}'s game is unchanged")
    public void gameUnchanged(String who) {
        var c = world.player(who).client();
        String other = opponent(who);
        assertEquals(lastMoveBefore, c.lastMove(other), "the same board");
        assertEquals("Connected", c.status());
        assertEquals(List.of(), world.mesh.airLog().subList(world.airMark, world.mesh.airLog().size()),
                "reconnecting sends nothing on air");
        assertTrue(new PlaySteps(world).play(who, "g1-f3"), who + " can move");
        world.letMessagesTravel();
        assertEquals("g1-f3", world.player(other).client().lastMove(who), "and the move arrives");
    }

    static String opponent(String who) {
        return who.equals("Rocca") ? "Colle" : "Rocca";
    }
}
