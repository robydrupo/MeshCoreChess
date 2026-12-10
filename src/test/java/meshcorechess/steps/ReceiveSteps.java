package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import meshcorechess.client.ChatLine;
import meshcorechess.fake.AirPacket;
import meshcorechess.game.GameCodec;
import meshcorechess.game.GameMessage;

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

    /** Rocca is played by a script that sends raw game messages and answers nothing. */
    @When("{word} receives a move for a game {word} doesn't have")
    public void moveForUnknownGame(String who, String alsoWho) {
        world.scripts.put(opponent(who), (from, text) -> null);
        world.players("Rocca", "Colle");
        receiver = who;
        world.airMark = world.mesh.airLog().size();
        sendStaleMove(5);
    }

    @Then("{word} replies {string} once")
    public void repliesOnce(String who, String what) {
        assertEquals("game not found", what, "the only reply this step knows");
        assertEquals(List.of(GameCodec.encode(new GameMessage.Close(STALE_GAME, GameMessage.CloseReason.UNKNOWN_GAME))),
                world.scripted.get(opponent(who)).received());
    }

    @Then("further messages for that game get no reply for an hour")
    public void noFurtherReplyForAnHour() {
        for (int i = 0; i < 5; i++) {
            world.scheduler.advance(10 * 60_000); // one every 10 minutes: 50 minutes in all
            sendStaleMove(7 + 2 * i);
        }
        assertEquals(1, world.scripted.get(opponent(receiver)).received().size(),
                "still one reply: " + world.scripted.get(opponent(receiver)).received());
        assertEquals(List.of(), world.player(receiver).client().games(), "no game appeared");
    }

    private static final String STALE_GAME = "Zz";

    private String chatText;
    private String chatSender;

    /** During a game: Rocca (White) has played e2-e4 and it is Colle's turn. */
    @When("{word} sends {word} the text {string}")
    public void sendsText(String who, String to, String text) {
        startGameIfNone();
        world.airMark = world.mesh.airLog().size();
        assertTrue(world.player(who).client().sendChat(to, text), "chat accepted");
        world.letMessagesTravel();
        chatText = text;
        chatSender = who;
        receiver = to;
    }

    @Then("{word} sees it in the chat panel")
    public void seesItInTheChatPanel(String who) {
        assertEquals(List.of(new ChatLine(false, chatText)), world.player(who).client().chat(chatSender));
    }

    @Then("the game is not affected")
    public void gameNotAffected() {
        for (String name : List.of(chatSender, receiver)) {
            var c = world.player(name).client();
            assertEquals("e2-e4", c.lastMove(opponent(name)), name + "'s board");
            assertEquals(name.equals(receiver), c.games().get(0).yourTurn(), name + "'s turn");
            assertEquals(List.of(), c.notices(), name + "'s notices");
        }
        assertEquals("Delivered", world.player("Rocca").client().myMoveState("Colle").label(),
                "chat is not a move: Rocca's e2-e4 is not Seen");
        assertEquals(List.of(chatSender + " DM", receiver + " ACK"),
                onAir().stream().map(a -> a.from() + " " + a.kind()).toList(), "one message, one ACK");
    }

    /** "~M" and a game ID, like a move, but too short to be one (protocol §3). */
    @When("{word} sends {word} a text that starts with {string} but is not a valid game message")
    public void sendsLookalike(String who, String to, String prefix) {
        sendsText(who, to, prefix + "MKq hi");
    }

    @Then("{word} sees it as chat")
    public void seesItAsChat(String who) {
        seesItInTheChatPanel(who);
        gameNotAffected();
    }

    private void startGameIfNone() {
        world.players("Rocca", "Colle");
        if (world.player("Rocca").client().games().isEmpty()) {
            new PlaySteps(world).playingGame("Rocca", "Colle", "Kq", "Rocca");
            assertTrue(new PlaySteps(world).play("Rocca", "e2-e4"));
            world.letMessagesTravel();
        }
    }

    private void sendStaleMove(int ply) {
        String text = GameCodec.encode(new GameMessage.Move(STALE_GAME, ply, 12, 28, (char) 0, "AA", false));
        world.scripted.get(opponent(receiver)).send(receiver, text);
        world.letMessagesTravel();
    }

    private List<AirPacket> onAir() {
        return world.mesh.airLog().subList(world.airMark, world.mesh.airLog().size());
    }

    private static String opponent(String who) {
        return who.equals("Rocca") ? "Colle" : "Rocca";
    }
}
