package meshcorechess.client;

/** What the player knows about the last message they sent in a game (protocol §5). */
public enum MoveState {
    SENDING("Sending"), DELIVERED("Delivered"), SEEN("Seen"), NOT_DELIVERED("Not delivered");

    private final String label;

    MoveState(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
