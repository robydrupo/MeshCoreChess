package meshcorechess.client;

/** One line of the chat panel with a contact: {@code mine} = written by this player. Kept in memory only. */
public record ChatLine(boolean mine, String text) {
}
