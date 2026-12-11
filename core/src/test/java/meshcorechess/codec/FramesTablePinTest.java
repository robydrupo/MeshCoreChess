package meshcorechess.codec;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

/**
 * {@code specs/codec/frames.md} is a pinned subset of MeshMac's language-neutral table: every row must be
 * identical to a row of {@code ../MeshMac/Specs/codec/frames.md}. Skipped when MeshMac is not next to this project.
 */
class FramesTablePinTest {

    private static final Path MESHMAC_FRAMES = Path.of("../MeshMac/Specs/codec/frames.md");

    @Test
    void everyPinnedRowIsIdenticalToARowInMeshMac() throws Exception {
        List<FrameTable.Row> pinned = FrameTable.read(FrameTable.FRAMES).rows();
        assertFalse(pinned.isEmpty(), "the pinned table has no rows");

        assumeTrue(Files.exists(MESHMAC_FRAMES), "MeshMac not found next to this project: pin not checked");
        Set<String> meshMac = new HashSet<>(Files.readAllLines(MESHMAC_FRAMES));
        List<String> drifted = pinned.stream().map(FrameTable.Row::line).filter(l -> !meshMac.contains(l)).toList();
        assertEquals(List.of(), drifted, "rows that differ from MeshMac's table");
    }
}
