package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import meshcorechess.fake.FakeRadio;
import meshcorechess.fake.RawApp;
import meshcorechess.game.GameCodec;
import meshcorechess.game.GameMessage;

/** Steps for boards that differ (specs/scenarios/boards-differ.feature, MES-13). */
public class ResyncSteps {

    private static final int A1 = 0, A5 = 32;

    private final World world;

    public ResyncSteps(World world) {
        this.world = world;
    }

    /** After 1.e4 e5, Rocca's old install sends Colle ply 3 as a1-a5 (a rook jumping its own pawn). */
    @When("{word} receives a move that is illegal on {word}'s board")
    public void receivesIllegalMove(String who, String alsoWho) {
        String sender = opponent(who);
        PlaySteps play = new PlaySteps(world);
        play.playingGame(sender, who, "Kq", sender);
        play.play(sender, "e2-e4");
        world.letMessagesTravel();
        play.play(who, "e7-e5");
        world.letMessagesTravel();
        fromOldInstall(sender, who, GameCodec.encode(new GameMessage.Move("Kq", 3, A1, A5, (char) 0, "AA", false)));
        world.airMark = world.mesh.airLog().size();
    }

    @Then("{word}'s board is unchanged and frozen")
    public void unchangedAndFrozen(String who) {
        var c = world.player(who).client();
        String other = opponent(who);
        assertEquals("e7-e5", c.lastMove(other), "unchanged");
        assertTrue(c.boardFrozen(other), "frozen");
    }

    @Then("{word}'s client sends nothing on its own")
    public void sendsNothingOnItsOwn(String who) {
        world.scheduler.advance(3_600_000);
        assertEquals(List.of(), world.mesh.airLog().subList(world.airMark, world.mesh.airLog().size()).stream()
                .filter(a -> a.from().equals(who) && a.kind().equals("DM")).toList(), "nothing for an hour");
        assertFalse(world.player(who).client().canNudge(opponent(who)), "no nudge on a frozen board");
    }

    @When("{word} asks for {word}'s board")
    public void asksForBoard(String who, String other) {
        world.airMark = world.mesh.airLog().size();
        world.player(who).client().askForBoard(other);
        world.letMessagesTravel();
    }

    /** Same position, nothing frozen, and the next move goes through without a new alarm. */
    @Then("both continue from {word}'s position")
    public void bothContinue(String owner) {
        String asker = opponent(owner);
        var ownerClient = world.player(owner).client();
        var askerClient = world.player(asker).client();
        assertEquals(ownerClient.position(asker), askerClient.position(owner), "the same board");
        assertFalse(askerClient.boardFrozen(owner), asker + " can play again");
        int notices = askerClient.notices().size();
        assertTrue(new PlaySteps(world).play(owner, "g1-f3"), owner + " moves on");
        world.letMessagesTravel();
        assertEquals("g1-f3", askerClient.lastMove(owner), asker + " takes it");
        assertEquals(notices, askerClient.notices().size(), "no new alarm: the checksums agree again");
    }

    @Then("{word} is told that repetitions before this point are not counted")
    public void toldRepetitions(String who) {
        assertTrue(world.player(who).client().notices().contains("Repetitions before this point are not counted"),
                who + " sees " + world.player(who).client().notices());
    }

    private static final int B1 = 1, G1 = 6, E2 = 12, E7 = 52, C3 = 18, F3 = 21, E5 = 36, H8 = 63, H4 = 31;

    /**
     * After 1.e4 e5, Rocca's old install sends Colle 2.Nf3 with the right checksum, so Colle plays it; Rocca's
     * client plays 2.Nc3, which no longer fits on Colle's board. Colle's old install then sends Rocca an illegal
     * move. Both boards are frozen, at the same ply but different; both ask before either request arrives.
     */
    @When("{word} and {word} both ask for the other's board at the same time")
    public void bothAsk(String a, String b) {
        String white = "Rocca", black = "Colle";
        PlaySteps play = new PlaySteps(world);
        play.playingGame(white, black, "Kq", white);
        play.play(white, "e2-e4");
        world.letMessagesTravel();
        play.play(black, "e7-e5");
        world.letMessagesTravel();
        var start = meshcorechess.game.ChainHash.start("Kq", meshcorechess.game.GameMessage.Colour.WHITE)
                .then(E2, 28, (char) 0).then(E7, E5, (char) 0);
        fromOldInstall(white, black, GameCodec.encode(
                new GameMessage.Move("Kq", 3, G1, F3, (char) 0, start.then(G1, F3, (char) 0).check(), false)));
        assertEquals("g1-f3", world.player(black).client().lastMove(white), "Colle took the phantom move");
        play.play(white, "b1-c3");
        world.letMessagesTravel();
        fromOldInstall(black, white, GameCodec.encode(new GameMessage.Move("Kq", 4, H8, H4, (char) 0, "AA", false)));
        assertTrue(world.player(white).client().boardFrozen(black), "Rocca frozen");
        assertTrue(world.player(black).client().boardFrozen(white), "Colle frozen");
        assertFalse(world.player(white).client().position(black).equals(world.player(black).client().position(white)),
                "the boards differ");
        world.player(a).client().askForBoard(b);
        world.player(b).client().askForBoard(a);
        world.letMessagesTravel();
    }

    @Then("both end on the same board")
    public void bothSameBoard() {
        var rocca = world.player("Rocca").client();
        var colle = world.player("Colle").client();
        assertEquals(rocca.position("Colle"), colle.position("Rocca"), "the same board");
        assertFalse(rocca.boardFrozen("Colle"), "Rocca can play");
        assertFalse(colle.boardFrozen("Rocca"), "Colle can play");
        assertTrue(new PlaySteps(world).play("Colle", "g8-f6"), "Black moves on");
        world.letMessagesTravel();
        assertEquals("g8-f6", rocca.lastMove("Colle"), "and the checksums agree");
    }

    /** A second radio with the sender's key sends one text, then is switched off. */
    void fromOldInstall(String keyOwner, String to, String text) {
        String name = keyOwner + " (old install)";
        FakeRadio old = FakeRadio.withKeyOf(name, keyOwner, world.scheduler, world.mesh);
        old.addNeighbour(to);
        RawApp app = new RawApp(old);
        world.scheduler.runUntilIdle();
        app.sendText(to, 0, 1_767_240_000L, text);
        world.letMessagesTravel();
        world.mesh.remove(name);
    }

    static String opponent(String who) {
        return who.equals("Rocca") ? "Colle" : "Rocca";
    }
}
