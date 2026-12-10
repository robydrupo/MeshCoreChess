package meshcorechess.client;

/**
 * The client's log. Lines carry codes, sizes and timings only: never message text, names or keys (privacy rule,
 * protocol §11).
 */
public interface Log {

    void line(String line);

    static Log none() {
        return line -> {
        };
    }
}
