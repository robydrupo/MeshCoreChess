package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertTrue;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;

/** The game summary on a player's screen (MES-23): "reads" is one of its lines. */
public class SummarySteps {

    private final World world;

    public SummarySteps(World world) {
        this.world = world;
    }

    /** Fool's mate: the player named mates as Black. */
    @Given("{word} and {word} finished game {string} with {word} checkmate")
    public void finishedWithCheckmate(String a, String b, String game, String matersName) {
        String mater = matersName.replace("'s", "");
        String white = mater.equals(a) ? b : a;
        PlaySteps play = new PlaySteps(world);
        play.playingGame(a, b, game, white);
        String[] moves = {"f2-f3", "e7-e5", "g2-g4", "d8-h4"};
        for (int i = 0; i < moves.length; i++) {
            String who = i % 2 == 0 ? white : mater;
            assertTrue(play.play(who, moves[i]), who + " may play " + moves[i]);
            world.letMessagesTravel();
        }
    }

    @Then("{word} reads {string}")
    public void reads(String who, String line) {
        PlaySteps play = new PlaySteps(world);
        var summary = world.player(who).client().summary(play.opponent(who));
        assertTrue(summary.contains(line), who + " reads " + summary);
    }
}
