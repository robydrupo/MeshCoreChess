package meshcorechess.game;

/**
 * A game message, as sent in the text of a MeshCore direct message (docs/protocol.md §3). {@code game} and
 * {@code check} are the 2-digit values as sent; {@code ply} is mod 4096. {@code confirm} = the lower-case form,
 * "please reply" (§7.4).
 */
public sealed interface GameMessage {

    String game();

    enum Colour { WHITE, BLACK }

    enum CloseReason { DECLINED, CANCELLED, VERSION, UNKNOWN_GAME, BUSY }

    enum DrawAction { OFFER, ACCEPT, DECLINE }

    /** {@code ~I GG col ver}: invite; {@code inviter} = the inviter's colour; {@code version} 1 = digit A. */
    record Invite(String game, Colour inviter, int version, boolean confirm) implements GameMessage {
    }

    /** {@code ~A GG ver}. */
    record Accept(String game, int version, boolean confirm) implements GameMessage {
    }

    /** {@code ~X GG why}. Never lower case. */
    record Close(String game, CloseReason reason) implements GameMessage {
    }

    /** {@code ~M GG SS from to pro CC}: squares 0 (a1) to 63 (h8); {@code promotion} = 'q','r','b','n' or 0. */
    record Move(String game, int ply, int from, int to, char promotion, String check, boolean confirm)
            implements GameMessage {
    }

    /** {@code ~D GG SS act CC}. */
    record Draw(String game, int ply, DrawAction action, String check, boolean confirm) implements GameMessage {
    }

    /** {@code ~R GG SS CC}. */
    record Resign(String game, int ply, String check, boolean confirm) implements GameMessage {
    }

    /** {@code ~K GG SS CC}. Never lower case. */
    record Status(String game, int ply, String check) implements GameMessage {
    }

    /** {@code ~Q GG SS CC}. Never lower case. */
    record BoardRequest(String game, int ply, String check) implements GameMessage {
    }

    /** {@code ~F GG SS board CC}: the whole position in 46 digits (§3.5). Never lower case. */
    record FullBoard(String game, int ply, Board board, String check) implements GameMessage {
    }
}
