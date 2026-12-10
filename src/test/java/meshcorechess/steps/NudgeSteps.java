package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertTrue;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.When;

/** Steps for nudges (specs/scenarios/nudge.feature, MES-12). */
public class NudgeSteps {

    private static final long HOUR = 3_600_000;

    private final World world;

    public NudgeSteps(World world) {
        this.world = world;
    }

    @Given("{word}'s move is {string} and {word} has been silent for {int} hour")
    public void deliveredAndSilent(String who, String state, String other, int hours) {
        new PlaySteps(world).moveIs(who, "e2-e4", state);
        world.scheduler.advance(hours * HOUR);
    }

    @When("{word} nudges")
    public void nudges(String who) {
        String other = opponent(who);
        assertTrue(world.player(who).client().canNudge(other), who + " can nudge");
        world.airMark = world.mesh.airLog().size();
        world.player(who).client().nudge(other);
        world.scheduler.advance(60_000); // long enough for every try of the nudge and the answer
    }

    static String opponent(String who) {
        return who.equals("Rocca") ? "Colle" : "Rocca";
    }
}
