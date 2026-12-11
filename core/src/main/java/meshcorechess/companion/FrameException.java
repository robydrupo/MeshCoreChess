package meshcorechess.companion;

/** A frame from the radio that cannot be decoded (too short, too long, bad field). */
public final class FrameException extends RuntimeException {

    public FrameException(String message) {
        super(message);
    }
}
