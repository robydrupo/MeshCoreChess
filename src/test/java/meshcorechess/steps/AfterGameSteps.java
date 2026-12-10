package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

/** Steps for after a game (specs/scenarios/after-a-game.feature, MES-20). */
public class AfterGameSteps {

    private final World world;

    public AfterGameSteps(World world) {
        this.world = world;
    }

    /** "it": the finished game with the other player. */
    @When("{word} closes it")
    public void closesIt(String who) {
        world.airMark = world.mesh.airLog().size();
        world.player(who).client().closeGame(opponent(who));
        world.letMessagesTravel();
    }

    /** Gone also after the client is opened again: the saved game was deleted. */
    @Then("it is gone from {word}'s games and nothing is sent")
    public void goneAndNothingSent(String who) {
        assertEquals(List.of(), world.mesh.airLog().subList(world.airMark, world.mesh.airLog().size()), "on air");
        assertEquals(List.of(), world.player(who).client().games(), "games");
        world.stopClient(who);
        world.startClientAgain(who);
        assertEquals(List.of(), world.player(who).client().games(), "games after a restart");
    }

    private static String opponent(String who) {
        return who.equals("Rocca") ? "Colle" : "Rocca";
    }
}
