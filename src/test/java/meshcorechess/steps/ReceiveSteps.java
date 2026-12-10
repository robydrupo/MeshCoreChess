package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import meshcorechess.fake.AirPacket;

/** Steps for receiving (specs/scenarios/receiving.feature, MES-10). */
public class ReceiveSteps {

    private final World world;
    /** The move the receiver has, for "the same move arrives again". */
    private String receivedMove;
    private String receiver;

    public ReceiveSteps(World world) {
        this.world = world;
    }

    /** Colle's first ACK is lost, so Rocca's radio never confirms and Rocca's client sends the move again. */
    @Given("{word} has received {word}'s move {word}")
    public void hasReceived(String who, String from, String move) {
        new PlaySteps(world).playingGame(from, who, "Kq", from);
        world.mesh.dropNext(who, "ACK");
        assertTrue(new PlaySteps(world).play(from, move));
        world.scheduler.advance(1_000); // the first try arrives; the next one is due after 3.35 s
        assertEquals(move, world.player(who).client().lastMove(from));
        receivedMove = move;
        receiver = who;
    }

    @When("the same move arrives again")
    public void sameMoveAgain() {
        world.airMark = world.mesh.airLog().size();
        world.letMessagesTravel();
        String sender = opponent(receiver);
        assertEquals(1, onAir().stream().filter(a -> a.from().equals(sender) && a.kind().equals("DM")).count(),
                "the move went on air again");
    }

    @Then("{word}'s board is unchanged")
    public void boardUnchanged(String who) {
        var c = world.player(who).client();
        assertEquals(receivedMove, c.lastMove(opponent(who)));
        assertTrue(c.games().get(0).yourTurn(), "applied once: still " + who + "'s turn");
        assertEquals(List.of(), c.notices(), "no alarm");
    }

    @Then("{word} sends nothing")
    public void sendsNothing(String who) {
        assertEquals(List.of(), onAir().stream().filter(a -> a.from().equals(who) && !a.kind().equals("ACK"))
                .map(a -> a.kind() + " " + a.route()).toList(), "only the radio's ACKs");
    }

    private List<AirPacket> onAir() {
        return world.mesh.airLog().subList(world.airMark, world.mesh.airLog().size());
    }

    private static String opponent(String who) {
        return who.equals("Rocca") ? "Colle" : "Rocca";
    }
}
