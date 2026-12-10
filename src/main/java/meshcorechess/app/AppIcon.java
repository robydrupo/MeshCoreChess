package meshcorechess.app;

import java.awt.Image;
import java.awt.Taskbar;
import java.awt.Window;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

/** The app's icon, in the sizes the systems ask for (made from packaging/icon/icon-1024.png). */
public final class AppIcon {

    private static final int[] SIZES = {16, 32, 64, 128, 256, 512};

    private AppIcon() {
    }

    public static List<Image> images() {
        List<Image> images = new ArrayList<>();
        for (int s : SIZES) {
            try (InputStream in = AppIcon.class.getResourceAsStream("/meshcorechess/icon/icon-" + s + ".png")) {
                if (in != null) {
                    images.add(ImageIO.read(in));
                }
            } catch (IOException e) {
                // a missing icon is not worth stopping the app for
            }
        }
        return images;
    }

    /** The window's icon, and the Dock's or taskbar's where the system allows it. */
    public static void applyTo(Window window) {
        List<Image> images = images();
        if (images.isEmpty()) {
            return;
        }
        window.setIconImages(images);
        if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
            Taskbar.getTaskbar().setIconImage(images.get(images.size() - 1));
        }
    }
}
