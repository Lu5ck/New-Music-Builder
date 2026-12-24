package newmusicbuilder.ui;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.swing.DropMode;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import newmusicbuilder.project.NaturalOrder;

/** Lets files be dropped onto a component. */
final class FileDrop extends TransferHandler {
    private final Consumer<List<File>> action;

    private FileDrop(Consumer<List<File>> action) {
        this.action = action;
    }

    static void accept(JComponent component, Consumer<List<File>> action) {
        component.setTransferHandler(new FileDrop(action));
    }

    /** Lets files be dropped onto the entries of a list. The action gets the index of the entry. */
    static void acceptOnEntries(JList<?> list, BiConsumer<Integer, List<File>> action) {
        list.setDropMode(DropMode.ON);
        list.setTransferHandler(new TransferHandler() {
            @Override
            public boolean canImport(TransferSupport support) {
                return support.isDrop() && support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
                        && ((JList.DropLocation) support.getDropLocation()).getIndex() >= 0;
            }

            @Override
            public boolean importData(TransferSupport support) {
                if (!canImport(support)) {
                    return false;
                }
                int index = ((JList.DropLocation) support.getDropLocation()).getIndex();
                return receive(support, files -> action.accept(index, files));
            }
        });
    }

    @Override
    public boolean canImport(TransferSupport support) {
        return support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
    }

    @Override
    public boolean importData(TransferSupport support) {
        return receive(support, action);
    }

    @SuppressWarnings("unchecked")
    static boolean receive(TransferSupport support, Consumer<List<File>> action) {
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
        sorted.sort(Comparator.comparing(File::getPath, NaturalOrder.COMPARATOR));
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
}
