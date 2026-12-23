package newmusicbuilder;

import com.formdev.flatlaf.FlatDarkLaf;
import javax.swing.SwingUtilities;
import newmusicbuilder.ui.MainWindow;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        // The menu bar belongs at the top of the screen on a Mac.
        System.setProperty("apple.laf.useScreenMenuBar", "true");
        SwingUtilities.invokeLater(() -> {
            FlatDarkLaf.setup();
            new MainWindow().setVisible(true);
        });
    }
}
