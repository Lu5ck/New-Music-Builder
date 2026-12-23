package newmusicbuilder.ui;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;

/** Lets files be dropped onto a component. */
final class FileDrop extends TransferHandler {
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    /** Compares numbers by their value, so that "2" comes before "10". */
    static final Comparator<String> NATURAL_ORDER = Comparator
            .comparing((String text) -> padNumbers(text), String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Comparator.naturalOrder());

    private final Consumer<List<File>> action;

    private FileDrop(Consumer<List<File>> action) {
        this.action = action;
    }

    static void accept(JComponent component, Consumer<List<File>> action) {
        component.setTransferHandler(new FileDrop(action));
    }

    @Override
    public boolean canImport(TransferSupport support) {
        return support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
    }

    @Override
    @SuppressWarnings("unchecked")
    public boolean importData(TransferSupport support) {
        try {
            List<File> files =
                    (List<File>) support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
            // Leave the drop first; the action may open a dialog.
            SwingUtilities.invokeLater(() -> action.accept(files));
            return true;
        } catch (UnsupportedFlavorException | IOException e) {
            return false;
        }
    }

    /** All files in name order, including those in folders. */
    static List<File> expand(List<File> files) {
        List<File> expanded = new ArrayList<>();
        List<File> sorted = new ArrayList<>(files);
        sorted.sort(Comparator.comparing(File::getPath, NATURAL_ORDER));
        for (File file : sorted) {
            File[] children = file.isDirectory() ? file.listFiles() : null;
            if (children != null) {
                expanded.addAll(expand(Arrays.asList(children)));
            } else {
                expanded.add(file);
            }
        }
        return expanded;
    }

    private static String padNumbers(String text) {
        return NUMBER.matcher(text).replaceAll(match -> Matcher.quoteReplacement(
                "0".repeat(Math.max(0, 12 - match.group().length())) + match.group()));
    }
}
