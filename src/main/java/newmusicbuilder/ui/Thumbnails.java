package newmusicbuilder.ui;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.swing.ImageIcon;
import javax.swing.SwingUtilities;
import newmusicbuilder.image.Images;

/** Small versions of pictures, loaded in the background. Use it on the event thread only. */
final class Thumbnails {
    static final int SIZE = 64;
    private static final ImageIcon EMPTY = new ImageIcon(new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB));

    private final Map<String, ImageIcon> icons = new HashMap<>();
    private final ExecutorService loader = Executors.newFixedThreadPool(2, task -> {
        Thread thread = new Thread(task, "thumbnails");
        thread.setDaemon(true);
        return thread;
    });

    /** Returns an empty icon at first, and calls the action once the picture is loaded. */
    ImageIcon get(String reference, Runnable loaded) {
        ImageIcon icon = icons.get(reference);
        if (icon != null) {
            return icon;
        }
        icons.put(reference, EMPTY);
        if (!reference.isEmpty()) {
            loader.execute(() -> {
                try {
                    ImageIcon thumbnail = new ImageIcon(Images.thumbnail(reference, SIZE));
                    SwingUtilities.invokeLater(() -> {
                        icons.put(reference, thumbnail);
                        loaded.run();
                    });
                } catch (IOException e) {
                    // It stays empty.
                }
            });
        }
        return EMPTY;
    }

    /** Pictures have been replaced. */
    void clear() {
        icons.clear();
    }
}
