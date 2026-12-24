package newmusicbuilder.ui;

import com.formdev.flatlaf.FlatClientProperties;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import newmusicbuilder.AppDirs;
import newmusicbuilder.assets.Assets;
import newmusicbuilder.assets.Picture;
import newmusicbuilder.assets.PictureCatalog;
import newmusicbuilder.audio.Ffmpeg;
import newmusicbuilder.export.Exporter;
import newmusicbuilder.export.Names;
import newmusicbuilder.image.CoverTextures;
import newmusicbuilder.model.Appearance;
import newmusicbuilder.model.AppearanceKind;
import newmusicbuilder.model.GeneratedImage;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Project;
import newmusicbuilder.model.Side;
import newmusicbuilder.model.Track;
import newmusicbuilder.project.MissingFiles;
import newmusicbuilder.project.ProjectJson;
import newmusicbuilder.project.Session;

/** The window with everything in it. */
public final class MainWindow extends JFrame {
    private static final int MAX_LISTED_FILES = 10;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Session session = Session.load();
    private final PictureCatalog catalog = new PictureCatalog();
    private final Thumbnails thumbnails = new Thumbnails();
    private final FileDialogs dialogs = new FileDialogs(this, session);
    /** Works through one thing after the other, so that the last choice of a cover wins. */
    private final ExecutorService background = Executors.newSingleThreadExecutor(MainWindow::daemon);
    private final ExecutorService lengthReaders = Executors.newFixedThreadPool(3, MainWindow::daemon);
    private final Timer saveTimer = new Timer(800, event -> saveSession());

    private final DefaultListModel<MediaRow> rows = new DefaultListModel<>();
    private final JList<MediaRow> rowList = new JList<>(rows);
    private final JMenu recentMenu = new JMenu("Open recent");
    private final JTextArea log = new JTextArea(5, 40);
    private final JProgressBar progress = new JProgressBar();
    private final JButton exportButton = new JButton("Export mod");
    private final JButton openFolderButton =
            Ui.button("Open folder", "Open the exported pack", event -> openExportFolder());
    private final ModPanel modPanel;
    private final RowPanel rowPanel;
    private final LibraryPanel libraryPanel;
    private Exporter exporter;

    public MainWindow() {
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                exit();
            }
        });
        try (InputStream icon = Assets.open(Assets.reference("AppIcon/NMB-Ico256.png"))) {
            setIconImage(ImageIO.read(icon));
        } catch (IOException e) {
            // The default icon will do.
        }
        saveTimer.setRepeats(false);
        setJMenuBar(createMenu());

        libraryPanel = new LibraryPanel(this, session.library);
        rowPanel = new RowPanel(this);
        modPanel = new ModPanel(this);
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Music", createMusicTab());
        tabs.addTab("Mod", modPanel);
        JPanel projectButtons = Ui.row(
                Ui.button("Open project (.json)...",
                        "Open a project file of this program or of the original New Music Builder", event -> openProject()),
                Ui.button("Save project (.json)", "Save the project, to open it again later",
                        event -> save(session.projectFile)));
        projectButtons.setBorder(BorderFactory.createEmptyBorder(0, 24, 0, 8));
        tabs.putClientProperty(FlatClientProperties.TABBED_PANE_TRAILING_COMPONENT, projectButtons);

        exportButton.putClientProperty("FlatLaf.style",
                "background: $Button.default.background; foreground: $Button.default.foreground");
        exportButton.addActionListener(event -> exportOrCancel());
        progress.setStringPainted(true);
        progress.setString("");
        JPanel exportRow = new JPanel(new BorderLayout(8, 0));
        exportRow.add(progress, BorderLayout.CENTER);
        exportRow.add(Ui.row(exportButton, openFolderButton), BorderLayout.EAST);
        log.setEditable(false);
        log.setLineWrap(true);
        log.setWrapStyleWord(true);
        JPanel bottom = new JPanel(new BorderLayout(0, 6));
        bottom.setBorder(BorderFactory.createEmptyBorder(6, 8, 8, 8));
        bottom.add(exportRow, BorderLayout.NORTH);
        bottom.add(new JScrollPane(log), BorderLayout.CENTER);

        add(tabs, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        setMinimumSize(new Dimension(1160, 680));
        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        setSize(Math.min(1280, screen.width), Math.min(900, screen.height - 40));
        setLocationRelativeTo(null);

        if (session.project.workshopFolder.isBlank() && AppDirs.findWorkshopFolder() != null) {
            session.project.workshopFolder = AppDirs.findWorkshopFolder().toString();
        }
        showProject();
    }

    static Thread daemon(Runnable task) {
        Thread thread = new Thread(task, "background");
        thread.setDaemon(true);
        return thread;
    }

    private JSplitPane createMusicTab() {
        rowList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        rowList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean selected, boolean focused) {
                MediaRow row = (MediaRow) value;
                int songs = row.sideA.size() + row.sideB.size();
                String text = (row.name.isBlank() ? "(no name)" : row.name) + "  \u2013  "
                        + (row.singles ? "singles, " : "") + songs + (songs == 1 ? " song" : " songs");
                super.getListCellRendererComponent(list, text, index, selected, focused);
                setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
                return this;
            }
        });
        rowList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && rowList.getSelectedValue() != null) {
                rowPanel.stopEditing();
                rowPanel.show(rowList.getSelectedValue());
            }
        });
        FileDrop.acceptOnEntries(rowList, (index, files) -> {
            rowList.setSelectedIndex(index);
            addSongs(files, Side.A);
        });
        JPanel albums = new JPanel(new BorderLayout(0, 6));
        albums.setBorder(BorderFactory.createEmptyBorder(8, 8, 0, 0));
        JPanel buttons = Ui.row(
                Ui.button("Add", "Add an album or a list of singles", event -> addRow()),
                Ui.button("Remove", "Remove the selected entry", event -> removeRow()),
                Ui.button("Up", null, event -> moveRow(-1)),
                Ui.button("Down", null, event -> moveRow(1)));
        albums.add(buttons, BorderLayout.NORTH);
        albums.add(new JScrollPane(rowList, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER), BorderLayout.CENTER);
        JSplitPane left = new JSplitPane(JSplitPane.VERTICAL_SPLIT, albums, libraryPanel);
        left.setDividerSize(8);
        left.setDividerLocation(170);
        left.setResizeWeight(0.3);
        albums.setMinimumSize(new Dimension(0, 90));
        libraryPanel.setMinimumSize(new Dimension(0, 230));
        int width = Math.max(buttons.getPreferredSize().width + 8, libraryPanel.getPreferredSize().width);
        left.setMinimumSize(new Dimension(width, 0));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, rowPanel);
        split.setDividerLocation(width);
        return split;
    }

    private JMenuBar createMenu() {
        JMenu file = new JMenu("File");
        file.add(item("New project", KeyEvent.VK_N, 0, this::newProject));
        file.add(item("Open project (.json)...", KeyEvent.VK_O, 0, this::openProject));
        file.add(recentMenu);
        Path originalSession = AppDirs.originalSession();
        if (originalSession != null) {
            JMenuItem item = new JMenuItem("Import last session of the original New Music Builder");
            item.addActionListener(event -> {
                if (mayCloseProject()) {
                    open(originalSession);
                }
            });
            file.add(item);
        }
        file.addSeparator();
        file.add(item("Save project (.json)", KeyEvent.VK_S, 0, () -> save(session.projectFile)));
        file.add(item("Save project as...", KeyEvent.VK_S, KeyEvent.SHIFT_DOWN_MASK, () -> save(null)));
        file.addSeparator();
        file.add(item("Exit", KeyEvent.VK_Q, 0, this::exit));
        JMenuBar bar = new JMenuBar();
        bar.add(file);
        return bar;
    }

    private static JMenuItem item(String text, int key, int modifiers, Runnable action) {
        JMenuItem item = new JMenuItem(text);
        item.setAccelerator(
                KeyStroke.getKeyStroke(key, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() | modifiers));
        item.addActionListener(event -> action.run());
        return item;
    }

    // ---------------------------------------------------------------- used by the panels

    Project project() {
        return session.project;
    }

    PictureCatalog catalog() {
        return catalog;
    }

    Thumbnails thumbnails() {
        return thumbnails;
    }

    FileDialogs dialogs() {
        return dialogs;
    }

    /** Call this after every change of the project. */
    void changed() {
        saveTimer.restart();
    }

    /** The name, type or number of songs of a row is different now. */
    void rowChanged() {
        rowList.repaint();
    }

    /** Another row is shown now, or it has other songs. */
    void albumChanged(MediaRow row) {
        libraryPanel.showAlbum(row);
    }

    /** Adds songs to the row that is shown. */
    void addSongs(List<File> files, Side side) {
        rowPanel.addSongs(files, side);
    }

    void log(String text) {
        log.append((log.getText().isEmpty() ? "" : "\n") + LocalTime.now().format(TIME) + "  " + text);
        log.setCaretPosition(log.getDocument().getLength());
    }

    /** Reads the lengths of songs in the background. */
    void readDurations(List<Track> tracks) {
        Project project = project();
        Ffmpeg ffmpeg = new Ffmpeg();
        // The same song is often used several times.
        Map<String, List<Track>> tracksByFile = tracks.stream()
                .collect(Collectors.groupingBy(track -> track.sourcePath, LinkedHashMap::new, Collectors.toList()));
        tracksByFile.forEach((path, sameSong) -> lengthReaders.execute(() -> {
            String duration = project == project() ? ffmpeg.duration(Path.of(path)) : "";
            if (!duration.isEmpty()) {
                SwingUtilities.invokeLater(() -> {
                    sameSong.forEach(track -> track.duration = duration);
                    rowPanel.lengthsChanged();
                    changed();
                });
            }
        }));
    }

    /** Makes the pictures that a row does not have yet, if that is supposed to happen by itself. */
    void makeMissingTextures(MediaRow row) {
        if (project().automaticTextures && Assets.isFile(row.coverPath)) {
            makeTextures(row, true);
        }
    }

    void makeTextures(MediaRow row, boolean onlyMissing) {
        Project project = project();
        String normalized = CoverTextures.normalizePath(row.coverPath);
        List<AppearanceKind> kinds = new ArrayList<>(CoverTextures.kindsFor(row));
        if (onlyMissing) {
            kinds.removeIf(kind -> project.generatedImages.stream().anyMatch(image -> image.kind == kind
                    && image.coverPath.equals(normalized) && Assets.isFile(image.inventory) && Assets.isFile(image.world)));
        }
        renderTextures(row, kinds, images -> {
            CoverTextures.apply(project, row, images);
            log("Made textures from " + Names.fileName(row.coverPath)
                    + (row.singles ? ". Select songs and click the new picture to use it." : "."));
        });
    }

    /** Makes pictures again whose files are gone. The other pictures of the row stay as they are. */
    private void restoreTextures(MediaRow row) {
        Project project = project();
        Map<AppearanceKind, List<Appearance>> lost = CoverTextures.lost(row);
        if (!lost.isEmpty() && !Assets.isFile(row.coverPath)) {
            lost.values().forEach(pictures -> pictures.forEach(picture -> picture.set(new Appearance())));
            log("The pictures of \"" + row.name + "\" that were made from its cover are gone, and so is the cover. "
                    + "The standard pictures are used instead.");
            return;
        }
        renderTextures(row, List.copyOf(lost.keySet()), images -> {
            CoverTextures.restore(project, lost, images);
            log("Made the textures of \"" + row.name + "\" again, because their files are gone.");
        });
    }

    private void renderTextures(MediaRow row, List<AppearanceKind> kinds, Consumer<List<GeneratedImage>> whenDone) {
        if (kinds.isEmpty()) {
            return;
        }
        Project project = project();
        String cover = row.coverPath;
        Picture cassetteShell = CoverTextures.shell(catalog, project, row, AppearanceKind.CASSETTE);
        Picture caseShell = CoverTextures.shell(catalog, project, row, AppearanceKind.CASE);
        background.execute(() -> {
            try {
                List<GeneratedImage> images = CoverTextures.render(
                        cover, kinds, cassetteShell, caseShell, AppDirs.generatedTextures());
                SwingUtilities.invokeLater(() -> {
                    if (project != project() || !project.rows.contains(row) || !row.coverPath.equals(cover)) {
                        return;
                    }
                    whenDone.accept(images);
                    thumbnails.clear();
                    if (rowList.getSelectedValue() == row) {
                        rowPanel.picturesChanged();
                    }
                    changed();
                });
            } catch (IOException | RuntimeException e) {
                SwingUtilities.invokeLater(() -> log("Could not make textures from " + cover + ": " + e.getMessage()));
            }
        });
    }

    // ---------------------------------------------------------------- rows

    private void showRows(int selected) {
        rows.clear();
        rows.addAll(project().rows);
        rowList.setSelectedIndex(Math.min(selected, rows.size() - 1));
        rowList.ensureIndexIsVisible(rowList.getSelectedIndex());
    }

    private void addRow() {
        rowPanel.stopEditing();
        project().addRow();
        showRows(project().rows.size() - 1);
        changed();
    }

    private void removeRow() {
        MediaRow row = rowList.getSelectedValue();
        if (row == null || (!(row.sideA.isEmpty() && row.sideB.isEmpty())
                && JOptionPane.showConfirmDialog(this, "Remove \"" + row.name + "\" with all its songs?", "Remove",
                        JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION)) {
            return;
        }
        int index = rowList.getSelectedIndex();
        project().rows.remove(row);
        if (project().rows.isEmpty()) {
            project().addRow();
        }
        showRows(index);
        changed();
    }

    private void moveRow(int direction) {
        int index = rowList.getSelectedIndex();
        if (index >= 0 && index + direction >= 0 && index + direction < project().rows.size()) {
            Collections.swap(project().rows, index, index + direction);
            showRows(index + direction);
            changed();
        }
    }

    // ---------------------------------------------------------------- projects

    private void showProject() {
        updateTitle();
        updateRecentMenu();
        modPanel.show(project());
        showRows(0);
        project().rows.forEach(this::restoreTextures);
        reportMissingFiles();
        readDurations(project().rows.stream().flatMap(row -> Stream.concat(row.sideA.stream(), row.sideB.stream()))
                .filter(track -> track.duration.isBlank() && Assets.isFile(track.sourcePath)).toList());
    }

    private void reportMissingFiles() {
        List<String> missing = List.copyOf(MissingFiles.of(project()));
        if (!missing.isEmpty()) {
            int more = missing.size() - MAX_LISTED_FILES;
            log("Files of this project are missing:\n  "
                    + String.join("\n  ", missing.subList(0, Math.min(missing.size(), MAX_LISTED_FILES)))
                    + (more > 0 ? "\n  and " + more + " more" : ""));
        }
    }

    private void updateTitle() {
        String name = session.projectFile == null ? "Unsaved project" : session.projectFile.getFileName().toString();
        setTitle((session.isModified() ? "*" : "") + name + " \u2013 New Music Builder");
    }

    private void updateRecentMenu() {
        recentMenu.removeAll();
        for (String path : session.recent) {
            JMenuItem item = new JMenuItem(path);
            item.addActionListener(event -> {
                if (mayCloseProject()) {
                    open(Path.of(path));
                }
            });
            recentMenu.add(item);
        }
        recentMenu.setEnabled(!session.recent.isEmpty());
    }

    private void saveSession() {
        updateTitle();
        try {
            session.save();
        } catch (IOException e) {
            log("Could not remember the current state: " + e.getMessage());
        }
    }

    /** Offers to save the project. */
    private boolean mayCloseProject() {
        rowPanel.stopEditing();
        if (!session.isModified()) {
            return true;
        }
        int answer = JOptionPane.showConfirmDialog(this, "Save the changes to the current project?", "New Music Builder",
                JOptionPane.YES_NO_CANCEL_OPTION);
        return answer == JOptionPane.NO_OPTION || (answer == JOptionPane.YES_OPTION && save(session.projectFile));
    }

    private void newProject() {
        if (mayCloseProject()) {
            Project project = Project.createDefault();
            // These are usually the same for all packs.
            project.workshopFolder = project().workshopFolder;
            project.author = project().author;
            project.shopModId = project().shopModId;
            session.project = project;
            session.projectFile = null;
            showProject();
            saveSession();
        }
    }

    private void openProject() {
        if (mayCloseProject()) {
            Path file = dialogs.openProject();
            if (file != null) {
                open(file);
            }
        }
    }

    private void open(Path file) {
        ProjectJson.Opened opened;
        try {
            opened = ProjectJson.open(file);
        } catch (IOException e) {
            session.recent.remove(file.toString());
            updateRecentMenu();
            JOptionPane.showMessageDialog(this, "The project cannot be opened.\n" + e.getMessage(), "Open project",
                    JOptionPane.ERROR_MESSAGE);
            return;
        }
        session.project = opened.project();
        session.projectFile = opened.foreign() ? null : file;
        if (opened.foreign()) {
            log("Imported " + file + ". This file belongs to the original New Music Builder and will not be changed. "
                    + "Save the project to a new file to keep it.");
        } else {
            session.addRecent(file);
            log("Opened " + file);
        }
        showProject();
        saveSession();
    }

    /** @param file where to save, or null to ask */
    private boolean save(Path file) {
        rowPanel.stopEditing();
        if (file == null) {
            file = dialogs.saveProject(Names.fileComponent(project().modName, "My pack"));
            if (file == null) {
                return false;
            }
        }
        try {
            ProjectJson.save(project(), file);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "The project cannot be saved.\n" + e.getMessage(), "Save project",
                    JOptionPane.ERROR_MESSAGE);
            return false;
        }
        session.projectFile = file;
        session.addRecent(file);
        updateRecentMenu();
        saveSession();
        log("Saved " + file);
        return true;
    }

    private void exit() {
        if (exporter != null) {
            int answer = JOptionPane.showConfirmDialog(this, "Cancel the export and exit?", "New Music Builder",
                    JOptionPane.YES_NO_OPTION);
            if (answer != JOptionPane.YES_OPTION) {
                return;
            }
            exporter.cancel();
        }
        // Unsaved changes are not lost, the next start continues with them.
        rowPanel.stopEditing();
        saveSession();
        dispose();
        // Not System.exit: a cancelled export still has to clean up.
    }

    // ---------------------------------------------------------------- export

    private void exportOrCancel() {
        if (exporter != null) {
            exportButton.setEnabled(false);
            exporter.cancel();
            return;
        }
        rowPanel.stopEditing();
        // The export works on a copy, so that the project can be edited meanwhile.
        Exporter next = new Exporter(ProjectJson.copy(project()), catalog, new Exporter.Listener() {
            @Override
            public void message(String text) {
                SwingUtilities.invokeLater(() -> log(text));
            }

            @Override
            public void problem(String text) {
                message("Problem: " + text);
            }

            @Override
            public void progress(int percent) {
                SwingUtilities.invokeLater(() -> {
                    if (exporter != null) {
                        progress.setValue(percent);
                        progress.setString("Songs " + percent + "%");
                    }
                });
            }
        });
        List<String> problems = next.problems();
        if (!problems.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this, String.join("\n", problems), "Cannot export yet", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (!mayExport(next)) {
            return;
        }
        exporter = next;
        exportButton.setText("Cancel");
        openFolderButton.setEnabled(false);
        progress.setValue(0);
        progress.setString("Writing files");
        new Thread(() -> export(next), "export").start();
    }

    /** Asks before anything gets lost. */
    private boolean mayExport(Exporter next) {
        boolean replaces = Files.exists(next.targetFolder());
        List<Track> missing = next.missingSongs();
        if (missing.isEmpty()) {
            return !replaces || JOptionPane.showConfirmDialog(this,
                    "This folder exists already and will be replaced with everything in it:\n" + next.targetFolder(),
                    "Export", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION;
        }
        JTextArea list = new JTextArea(missing.stream()
                .map(track -> (track.title.isEmpty() ? "(no title)" : track.title) + "  \u2013  "
                        + (track.sourcePath.isBlank() ? "(no file)" : track.sourcePath))
                .collect(Collectors.joining("\n")), Math.min(missing.size(), MAX_LISTED_FILES) + 1, 64);
        list.setEditable(false);
        list.setCaretPosition(0);
        String text = "The files of these songs are missing (" + missing.size() + "), and there is no known copy from the "
                + "last export.\nThey will not be in the mod.";
        if (replaces) {
            text += "\nThis folder will be replaced with everything in it:\n" + next.targetFolder();
        }
        Object[] options = {"Export without them", "Cancel"};
        return JOptionPane.showOptionDialog(this, new Object[] {text, new JScrollPane(list)}, "Songs are missing",
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1]) == 0;
    }

    private void export(Exporter running) {
        String result;
        try {
            Exporter.Result done = running.run();
            result = "Exported " + done.songs() + " songs and " + done.soldItems() + " shop items to " + done.folder()
                    + " (" + Exporter.formatSize(done.bytes()) + ")"
                    + (done.keptSongs() == 0 ? "" : ". " + done.keptSongs()
                            + " of the songs were kept from the last export, because their files are missing")
                    + (done.failedSongs() == 0 ? "" : ". " + done.failedSongs() + " songs are missing, see above.");
        } catch (CancellationException e) {
            result = "Export cancelled. Nothing was changed.";
        } catch (IOException | RuntimeException e) {
            result = "Export failed, nothing was changed: " + (e.getMessage() == null ? e : e.getMessage());
        }
        String text = result;
        SwingUtilities.invokeLater(() -> {
            exporter = null;
            log(text);
            progress.setValue(text.startsWith("Exported") ? 100 : 0);
            progress.setString(text.startsWith("Exported") ? "Done" : "");
            exportButton.setText("Export mod");
            exportButton.setEnabled(true);
            openFolderButton.setEnabled(true);
        });
    }

    private void openExportFolder() {
        if (!new File(project().workshopFolder.strip()).isDirectory()) {
            log("Choose the Workshop folder first.");
            return;
        }
        Path folder = new Exporter(project(), catalog, null).targetFolder();
        if (!Files.isDirectory(folder)) {
            log("There is no export in " + folder + " yet.");
            return;
        }
        try {
            Desktop.getDesktop().open(folder.toFile());
        } catch (IOException | UnsupportedOperationException e) {
            log("Cannot open " + folder);
        }
    }
}
