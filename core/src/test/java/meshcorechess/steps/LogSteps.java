package meshcorechess.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

/**
 * Steps for the diagnostic log (specs/scenarios/diagnostic-log.feature, MES-19). Lines are "date time TOPIC text";
 * this adapter is the only place that knows the words the client uses.
 */
public class LogSteps {

    private final World world;

    public LogSteps(World world) {
        this.world = world;
    }

    @When("{word} plays {word} and {word} receives it")
    public void playsAndReceives(String who, String move, String other) {
        assertTrue(new PlaySteps(world).play(who, move), who + " may play " + move);
        world.letMessagesTravel();
        assertEquals(move, world.player(other).client().lastMove(who));
    }

    @When("the Bluetooth link to {word}'s radio drops and comes back")
    public void linkDropsAndComesBack(String who) {
        new LinkSteps(world).dropsAndComesBack(who);
    }

    @Then("{word}'s log shows, in order:")
    public void logShows(String who, List<String> events) {
        List<String> lines = world.logs.getOrDefault(who, List.of());
        int from = 0;
        for (String event : events) {
            Pattern p = pattern(event);
            int found = -1;
            for (int i = from; i < lines.size(); i++) {
                if (p.matcher(lines.get(i)).matches()) {
                    found = i;
                    break;
                }
            }
            if (found < 0) {
                fail("no line for \"" + event + "\" after line " + from + " in " + who + "'s log:\n"
                        + String.join("\n", lines));
            }
            from = found + 1;
        }
    }

    private static final Pattern SENT = Pattern.compile("the move (\\S+) at ply (\\d+) sent");
    private static final Pattern DELIVERED = Pattern.compile("the move at ply (\\d+) delivered, with the time it took");

    /** A line: date, time, topic, then the words. */
    private static Pattern line(String topic, String words) {
        return Pattern.compile("\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d\\.\\d{3} " + topic + " +" + words);
    }

    private static Pattern pattern(String event) {
        Matcher m = SENT.matcher(event);
        if (m.matches()) {
            return line("SEND", ".*move " + Pattern.quote(m.group(1)) + " at ply " + m.group(2) + "\\b.*to the radio.*");
        }
        m = DELIVERED.matcher(event);
        if (m.matches()) {
            return line("SEND", ".*move at ply " + m.group(1) + "\\b.*delivered after \\d+ ms.*");
        }
        return switch (event) {
            case "the radio's ACK wait" -> line("SEND", ".*ACK wait \\d+ ms.*");
            case "the link lost" -> line("LINK", "lost.*");
            case "the wait before reconnecting" -> line("LINK", "next try in \\d+ ms.*");
            case "the link back" -> line("LINK", "ready.*");
            default -> throw new IllegalArgumentException("no log event \"" + event + "\"");
        };
    }
}
