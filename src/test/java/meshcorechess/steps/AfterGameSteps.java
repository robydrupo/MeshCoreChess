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

    /** The invite arrives as a new game with the same player; the old game is still there to review. */
    @Then("{word} gets the invite")
    public void getsTheInvite(String who) {
        var c = world.player(who).client();
        assertEquals(List.of(opponent(who)), c.invites().stream().map(i -> i.from()).toList(), "invites");
        assertEquals(List.of(), c.notices().stream().filter(n -> n.contains("Busy")).toList(), "no Busy");
        var inviter = world.player(opponent(who)).client();
        assertEquals(List.of(), inviter.notices().stream().filter(n -> n.contains("Busy")).toList(), "inviter: no Busy");
    }

    private static String opponent(String who) {
        return who.equals("Rocca") ? "Colle" : "Rocca";
    }
}
