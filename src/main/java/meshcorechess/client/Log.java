package meshcorechess.client;

/**
 * The client's log: readable lines, "date time TOPIC words" (MES-19). Moves may appear (owner's decision); node
 * names, keys and chat text never do (privacy rule, protocol §11).
 */
public interface Log {

    void line(String line);

    static Log none() {
        return line -> {
        };
    }
}
