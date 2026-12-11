package meshcorechess.codec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a codec table: a Markdown table whose rows are {@code | case | direction | hex | meaning | source |
 * confirmed |}. The format is shared with MeshMac (see {@code specs/codec/frames.md}).
 */
public record FrameTable(List<Row> rows) {

    /** Rows copied unchanged from MeshMac. */
    public static final Path FRAMES = Path.of("specs/codec/frames.md");
    /** Rows only this project has. */
    public static final Path FRAMES_LOCAL = Path.of("specs/codec/frames-local.md");

    public record Row(String line, String caseName, String direction, byte[] bytes, String meaning) {

        /** The frame name: the first word of the meaning. */
        public String name() {
            return meaning.split(" {2,}", 2)[0];
        }

        /** The meaning's fields: {@code key=value} pairs (quotes removed) and bare words (value ""). */
        public Map<String, String> fields() {
            Map<String, String> fields = new LinkedHashMap<>();
            String[] parts = meaning.split(" {2,}");
            for (int i = 1; i < parts.length; i++) {
                Matcher m = FIELD.matcher(parts[i]);
                if (m.matches()) {
                    String v = m.group(2);
                    fields.put(m.group(1), v.startsWith("\"") ? v.substring(1, v.length() - 1) : v);
                } else {
                    fields.put(parts[i], "");
                }
            }
            return fields;
        }

        /** The quoted text field of the meaning (e.g. a message's text), without quotes; null if none. */
        public String text() {
            for (String part : meaning.split(" {2,}")) {
                if (part.startsWith("\"") && part.endsWith("\"")) {
                    return part.substring(1, part.length() - 1);
                }
            }
            return null;
        }

        private static final Pattern FIELD = Pattern.compile("([a-z_]+)=(.*)");
    }

    public static FrameTable read(Path file) throws IOException {
        List<Row> rows = new ArrayList<>();
        for (String line : Files.readAllLines(file)) {
            if (!line.startsWith("| ") || line.startsWith("| case ") || line.startsWith("|---")) {
                continue;
            }
            String[] cells = line.split(" \\| ");
            String hex = cells[2].replace(" ", "");
            rows.add(new Row(line, cells[0].substring(2), cells[1], HexFormat.of().parseHex(hex), cells[3]));
        }
        return new FrameTable(rows);
    }
}
