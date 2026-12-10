package meshcorechess.rules;

/** A move the rules do not allow in the current position. */
public final class IllegalMoveException extends IllegalArgumentException {

    public IllegalMoveException(String message) {
        super(message);
    }
}
