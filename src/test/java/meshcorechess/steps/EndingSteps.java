package meshcorechess.steps;

import io.cucumber.java.en.When;

/** Steps for endings a player chooses (specs/scenarios/resign-draw.feature, MES-11). */
public class EndingSteps {

    private final World world;

    public EndingSteps(World world) {
        this.world = world;
    }

    @When("{word} resigns")
    public void resigns(String who) {
        startGameIfNone();
        world.player(who).client().resign(opponent(who));
        world.letMessagesTravel();
    }

    @When("{word} offers a draw")
    public void offersDraw(String who) {
        startGameIfNone();
        world.player(who).client().offerDraw(opponent(who));
        world.letMessagesTravel();
    }

    /** A game where Rocca (White) has played e2-e4 and Colle e7-e5: Rocca is to move. */
    void startGameIfNone() {
        world.players("Rocca", "Colle");
        if (world.player("Rocca").client().games().isEmpty()) {
            PlaySteps play = new PlaySteps(world);
            play.playingGame("Rocca", "Colle", "Kq", "Rocca");
            play.play("Rocca", "e2-e4");
            world.letMessagesTravel();
            play.play("Colle", "e7-e5");
            world.letMessagesTravel();
        }
    }

    static String opponent(String who) {
        return who.equals("Rocca") ? "Colle" : "Rocca";
    }
}
