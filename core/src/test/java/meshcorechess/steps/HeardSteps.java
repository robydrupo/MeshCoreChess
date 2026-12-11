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

    /**
     * Colle's adverts reach Rocca, but Rocca's messages do not reach Colle (e.g. the advert came a longer way), so
     * the resend ends "Not delivered" again before the second advert.
     */
    @When("{word}'s radio hears {word} twice within 5 minutes")
    public void hearsTwice(String who, String other) {
        frameMark = world.player(who).radio().framesFromApp().size();
        world.mesh.remove(other);
        world.player(who).radio().hearAdvertFrom(other);
        world.scheduler.advance(4 * 60_000);
        world.player(who).radio().hearAdvertFrom(other);
        world.scheduler.advance(4 * 60_000);
    }

    private int frameMark;

    @Then("the move is sent again")
    public void sentAgain() {
        assertEquals(1, movesSinceMark(), "one new attempt, delivered at once");
    }

    /** One new sequence of attempts: one CMD_SEND_TXT_MSG with attempt 0 (MyMesh.cpp:1121-1129). */
    @Then("the move is sent again only once")
    public void sentAgainOnce() {
        var frames = world.player("Rocca").radio().framesFromApp();
        long sequences = frames.subList(frameMark, frames.size()).stream()
                .filter(f -> f[0] == 2 && f[2] == 0).count();
        assertEquals(1, sequences, "the second time is within 10 minutes");
    }

    private long movesSinceMark() {
        return world.mesh.airLog().subList(world.airMark, world.mesh.airLog().size()).stream()
                .filter(a -> a.from().equals("Rocca") && a.kind().equals("DM")).count();
    }
}
