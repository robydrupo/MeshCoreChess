package meshcorechess.client;

/** What a player can do to a game, each a button with the same words in every app (MES-23). */
public enum Action {
    RESIGN("Resign"),
    OFFER_DRAW("Offer draw"),
    ACCEPT_DRAW("Accept draw"),
    DECLINE_DRAW("Decline draw"),
    NUDGE("Nudge"),
    RETRY("Retry"),
    ASK_FOR_BOARD("Ask for their board"),
    CLOSE_GAME("Close game");

    private final String label;

    Action(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
