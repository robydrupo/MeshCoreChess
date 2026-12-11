package meshcorechess.client;

/** A contact stored on the player's radio. Kept in memory only (privacy rule: never written to disk). */
public record Contact(String name, byte[] publicKey) {
}
