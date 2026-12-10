package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

/** Steps for an opponent heard again (specs/scenarios/heard-again.feature, MES-16). */
public class HeardSteps {

    private final World world;

    public HeardSteps(World world) {
        this.world = world;
    }

    @When("{word}'s radio hears {word}'s advert")
    public void hearsAdvert(String who, String other) {
        world.airMark = world.mesh.airLog().size();
        world.player(who).radio().hearAdvertFrom(other);
        world.letMessagesTravel();
    }

    @When("{word}'s radio hears {word} twice within 5 minutes")
    public void hearsTwice(String who, String other) {
        world.airMark = world.mesh.airLog().size();
        world.player(who).radio().hearAdvertFrom(other);
        world.letMessagesTravel();
        world.scheduler.advance(4 * 60_000);
        world.player(who).radio().hearAdvertFrom(other);
        world.letMessagesTravel();
    }

    @Then("the move is sent again")
    public void sentAgain() {
        assertEquals(1, movesSinceMark(), "one new attempt, delivered at once");
    }

    @Then("the move is sent again only once")
    public void sentAgainOnce() {
        assertEquals(1, movesSinceMark(), "the second time is within 10 minutes");
    }

    private long movesSinceMark() {
        return world.mesh.airLog().subList(world.airMark, world.mesh.airLog().size()).stream()
                .filter(a -> a.from().equals("Rocca") && a.kind().equals("DM")).count();
    }
}
