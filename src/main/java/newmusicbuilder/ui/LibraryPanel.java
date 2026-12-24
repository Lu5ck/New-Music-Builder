package newmusicbuilder.ui;

import com.formdev.flatlaf.FlatClientProperties;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import javax.swing.TransferHandler;
import javax.swing.UIManager;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Side;
import newmusicbuilder.project.Library;
import newmusicbuilder.project.Library.Entry;

/** Shows the library. Its songs can be dragged to an album, or added with a button. */
final class LibraryPanel extends JPanel {
    private final MainWindow window;
    private final Library library;
    private final ExecutorService scanner = Executors.newSingleThreadExecutor(MainWindow::daemon);

    private final JLabel heading = new JLabel();
    private final JTextField search = new JTextField();
    private final JTree tree = new JTree(new DefaultTreeModel(new DefaultMutableTreeNode()));
    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final JButton removeButton = Ui.button("Remove",
            "Take the selected folders out of the library. This does not delete any files.", event -> removeSelected());
    private final JCheckBox hideUsed =
            Ui.checkBox("Hide songs that are in this album", null, on -> showEntries());
    private final JButton addToA = Ui.button("", null, event -> addToAlbum(Side.A));
    private final JButton addToB =
            Ui.button("Add to B side", "Add the selected songs and folders to the B side", event -> addToAlbum(Side.B));

    private List<Entry> entries = List.of();
    /** Songs of the album that is shown next to the library. */
    private Set<Path> used = Set.of();
    private final Set<Path> known = new HashSet<>();
    private final Set<Path> expanded = new HashSet<>();
    private boolean searching;
    private volatile int scans;

    /** A folder or song in the tree. Folders only contain what is shown. */
    private static final class Node extends DefaultMutableTreeNode {
        final Entry entry;
        final int songs;

        Node(Entry entry, List<Node> children) {
            super(entry, entry.folder());
            this.entry = entry;
            this.songs = entry.folder() ? children.stream().mapToInt(node -> node.songs).sum() : entry.songCount();
            children.forEach(this::add);
        }

        void collectSongs(Collection<File> songs) {
            if (!entry.folder() && !entry.missing()) {
                songs.add(entry.path().toFile());
            }
            Collections.list(children()).forEach(child -> ((Node) child).collectSongs(songs));
        }
    }

    LibraryPanel(MainWindow window, Library library) {
        super(new BorderLayout(0, 6));
        this.window = window;
        this.library = library;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 0));

        JPanel buttons = Ui.row(
                Ui.button("Add folder...", "Add folders with music. You can also drop folders and songs on the library.",
                        event -> add(window.dialogs().musicFolders())),
                removeButton,
                Ui.button("Refresh", "Look for new songs in the folders", event -> scan()));
        search.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "Search");
        search.putClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON, true);
        Ui.onChange(search, text -> showEntries());
        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.add(heading, BorderLayout.NORTH);
        top.add(buttons, BorderLayout.CENTER);
        top.add(search, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.setLargeModel(true);
        tree.setCellRenderer(new Renderer());
        tree.setDragEnabled(true);
        tree.addTreeSelectionListener(event -> updateButtons());
        tree.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "remove");
        tree.getActionMap().put("remove", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                removeSelected();
            }
        });
        ToolTipManager.sharedInstance().registerComponent(tree);
        JLabel hint = new JLabel("<html><center>Add folders with music, or drop<br>folders and songs here.</center></html>",
                SwingConstants.CENTER);
        hint.setEnabled(false);
        content.add(hint, "hint");
        content.add(new JScrollPane(tree), "tree");
        add(content, BorderLayout.CENTER);
        TransferHandler transfers = new Transfers();
        tree.setTransferHandler(transfers);
        setTransferHandler(transfers);

        JPanel bottom = new JPanel(new BorderLayout(0, 6));
        bottom.add(hideUsed, BorderLayout.NORTH);
        bottom.add(Ui.row(addToA, addToB), BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        updateButtons();
        scan();
    }

    /** Call this when another album is shown, or when its songs are different now. */
    void showAlbum(MediaRow row) {
        addToA.setText(row.singles ? "Add to singles" : "Add to A side");
        addToA.setToolTipText("Add the selected songs and folders to the " + (row.singles ? "list of singles" : "A side"));
        addToB.setVisible(!row.singles);
        Set<Path> songs = new HashSet<>();
        Stream.concat(row.sideA.stream(), row.sideB.stream()).forEach(track -> {
            try {
                songs.add(Path.of(track.sourcePath).toAbsolutePath().normalize());
            } catch (InvalidPathException e) {
                // It cannot be in the library.
            }
        });
        if (!songs.equals(used)) {
            used = songs;
            if (hideUsed.isSelected()) {
                showEntries();
            } else {
                tree.repaint();
            }
        }
    }

    // ---------------------------------------------------------------- content

    private void add(List<File> files) {
        if (library.add(files.stream().map(File::toPath).toList())) {
            window.changed();
            scan();
        }
    }

    private void removeSelected() {
        if (removeButton.isEnabled()) {
            library.remove(selectedNodes().stream().map(node -> node.entry.path()).toList());
            window.changed();
            scan();
        }
    }

    /** Looks for the songs in the background. A newer scan replaces one that is still running. */
    private void scan() {
        int scan = ++scans;
        List<Path> paths = library.paths();
        heading.setText("Library (looking for songs...)");
        scanner.execute(() -> {
            List<Entry> found = Library.scan(paths, () -> scan != scans);
            SwingUtilities.invokeLater(() -> {
                if (scan == scans) {
                    entries = found;
                    heading.setText("Library (" + entries.stream().mapToInt(Entry::songCount).sum() + ")");
                    showEntries();
                }
            });
        });
    }

    /** Builds the tree again. What was open and selected stays like that. */
    private void showEntries() {
        if (!searching) {
            // Folders that are not shown now keep their state, too.
            for (int row = 0; row < tree.getRowCount(); row++) {
                Path path = ((Node) tree.getPathForRow(row).getLastPathComponent()).entry.path();
                if (tree.isExpanded(row)) {
                    expanded.add(path);
                } else {
                    expanded.remove(path);
                }
            }
        }
        Set<Path> selected = new HashSet<>();
        selectedNodes().forEach(node -> selected.add(node.entry.path()));
        for (Entry entry : entries) {
            if (known.add(entry.path())) {
                expanded.add(entry.path());
            }
        }

        String[] words = search.getText().toLowerCase(Locale.ROOT).strip().split("\\s+");
        searching = !search.getText().isBlank();
        DefaultMutableTreeNode root = new DefaultMutableTreeNode();
        for (Entry entry : entries) {
            Node node = filter(entry, "", words);
            if (node != null || (!searching && entry.songCount() == 0)) {
                root.add(node != null ? node : new Node(entry, List.of()));
            }
        }
        tree.setModel(new DefaultTreeModel(root));
        List<TreePath> selection = new ArrayList<>();
        for (int row = 0; row < tree.getRowCount(); row++) {
            TreePath path = tree.getPathForRow(row);
            Path file = ((Node) path.getLastPathComponent()).entry.path();
            if (searching || expanded.contains(file)) {
                tree.expandPath(path);
            }
            if (selected.contains(file)) {
                selection.add(path);
            }
        }
        tree.setSelectionPaths(selection.toArray(TreePath[]::new));
        cards.show(content, entries.isEmpty() ? "hint" : "tree");
        updateButtons();
    }

    /**
     * @param folders names of the folders that the entry is in; they are searched, too
     * @return null when there is nothing to show
     */
    private Node filter(Entry entry, String folders, String[] words) {
        String text = folders + "/" + entry.name().toLowerCase(Locale.ROOT);
        if (entry.folder()) {
            List<Node> children = new ArrayList<>();
            for (Entry child : entry.children()) {
                Node node = filter(child, text, words);
                if (node != null) {
                    children.add(node);
                }
            }
            return children.isEmpty() ? null : new Node(entry, children);
        }
        boolean hidden = hideUsed.isSelected() && used.contains(entry.path());
        return !hidden && Stream.of(words).allMatch(text::contains) ? new Node(entry, List.of()) : null;
    }

    // ---------------------------------------------------------------- selection

    private List<Node> selectedNodes() {
        TreePath[] paths = tree.getSelectionPaths();
        return paths == null ? List.of() : Stream.of(paths).map(path -> (Node) path.getLastPathComponent()).toList();
    }

    /** The selected songs, and those that are shown in the selected folders. */
    private List<File> selectedSongs() {
        Set<File> songs = new LinkedHashSet<>();
        selectedNodes().forEach(node -> node.collectSongs(songs));
        return List.copyOf(songs);
    }

    private void addToAlbum(Side side) {
        window.addSongs(selectedSongs(), side);
    }

    private void updateButtons() {
        List<Node> nodes = selectedNodes();
        // Only what was added to the library can be taken out again, but not single songs of a folder.
        removeButton.setEnabled(!nodes.isEmpty() && nodes.stream().allMatch(node -> node.getLevel() == 1));
        boolean hasSongs = nodes.stream().anyMatch(node -> node.songs > 0);
        addToA.setEnabled(hasSongs);
        addToB.setEnabled(hasSongs);
    }

    /** Songs leave the library as a list of files, so that they can be dropped wherever files can be dropped. */
    private final class Transfers extends TransferHandler {
        private boolean dragging;

        @Override
        public int getSourceActions(JComponent component) {
            return COPY;
        }

        @Override
        protected Transferable createTransferable(JComponent component) {
            List<File> songs = selectedSongs();
            dragging = !songs.isEmpty();
            return dragging ? new SongFiles(songs) : null;
        }

        @Override
        protected void exportDone(JComponent source, Transferable data, int action) {
            dragging = false;
        }

        @Override
        public boolean canImport(TransferSupport support) {
            return !dragging && support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
        }

        @Override
        public boolean importData(TransferSupport support) {
            return canImport(support) && FileDrop.receive(support, LibraryPanel.this::add);
        }
    }

    private record SongFiles(List<File> files) implements Transferable {
        @Override
        public DataFlavor[] getTransferDataFlavors() {
            return new DataFlavor[] {DataFlavor.javaFileListFlavor};
        }

        @Override
        public boolean isDataFlavorSupported(DataFlavor flavor) {
            return flavor.equals(DataFlavor.javaFileListFlavor);
        }

        @Override
        public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (!isDataFlavorSupported(flavor)) {
                throw new UnsupportedFlavorException(flavor);
            }
            return files;
        }
    }

    private final class Renderer extends DefaultTreeCellRenderer {
        @Override
        public Component getTreeCellRendererComponent(
                JTree tree, Object value, boolean selected, boolean open, boolean leaf, int row, boolean focused) {
            super.getTreeCellRendererComponent(tree, value, selected, open, leaf, row, focused);
            if (!(value instanceof Node node)) {
                return this;
            }
            Entry entry = node.entry;
            boolean inAlbum = !entry.folder() && used.contains(entry.path());
            setText(entry.name() + (entry.missing() ? "  (missing)" : entry.folder() ? "  (" + node.songs + ")" : ""));
            setIcon(!entry.folder() ? getLeafIcon() : open ? getOpenIcon() : getClosedIcon());
            setToolTipText(entry.path() + (inAlbum ? " (is in this album)" : ""));
            if (!selected && entry.missing()) {
                setForeground(new Color(0xE06C60));
            } else if (!selected && inAlbum) {
                setForeground(UIManager.getColor("Label.disabledForeground"));
            }
            return this;
        }
    }
}
