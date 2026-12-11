package meshcorechess.app;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.image.BufferedImage;
import java.util.List;

import org.junit.jupiter.api.Test;

class AppIconTest {

    /** Every size the systems ask for, from the title bar (16) to the Dock (512). */
    @Test
    void theIconComesInEverySizeWithTransparency() {
        List<Integer> sizes = AppIcon.images().stream().map(i -> {
            BufferedImage b = (BufferedImage) i;
            assertEquals(b.getWidth(), b.getHeight(), "square");
            assertEquals(true, b.getColorModel().hasAlpha(), "transparent corners");
            return b.getWidth();
        }).toList();
        assertEquals(List.of(16, 32, 64, 128, 256, 512), sizes);
    }
}
