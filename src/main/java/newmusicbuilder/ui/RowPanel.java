package newmusicbuilder.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import newmusicbuilder.assets.Assets;
import newmusicbuilder.model.MediaKind;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Track;
import newmusicbuilder.project.RowModes;

/** Edits one row of the project. */
final class RowPanel extends JPanel implements SongTable.Owner {
    private final MainWindow window;
    private final JTextField name = new JTextField();
    private final JRadioButton mixtape = new JRadioButton("Mixtape or album");
    private final JRadioButton singles = new JRadioButton("Singles");
    private final JTextField cover = new JTextField();
    private final JLabel coverPreview = new JLabel();
    private final JButton makeTextures;
    private final JCheckBox automaticTextures;
    private final Map<MediaKind, JCheckBox> enabled = new EnumMap<>(MediaKind.class);
    private final Map<MediaKind, JCheckBox> split = new EnumMap<>(MediaKind.class);
    private final PriceInput priceA = new PriceInput("A side", (row, price) -> row.priceA = price);
    private final PriceInput priceB = new PriceInput("B side", (row, price) -> row.priceB = price);
    private final PriceInput priceFull = new PriceInput("Both sides", (row, price) -> row.priceFull = price);
    private final JPanel prices = Ui.row(priceA, priceB, priceFull);
    private final JLabel singlesPriceHint = new JLabel("Set the price of each song in the table below.");
    private final CardLayout songCards = new CardLayout();
    private final JPanel songs = new JPanel(songCards);
    private final SongTable sideA;
    private final SongTable sideB;
    private final SongTable singleSongs;
    private final PicturePanel pictures;
    private MediaRow row;
    private boolean updating;

    RowPanel(MainWindow window) {
        super(new BorderLayout(0, 8));
        this.window = window;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        Ui.onChange(name, text -> edit(() -> {
            row.name = text;
            window.rowChanged();
        }));
        ButtonGroup modes = new ButtonGroup();
        modes.add(mixtape);
        modes.add(singles);
        mixtape.setToolTipText("One item that plays all songs, or one item per side");
        singles.setToolTipText("Every song is an item of its own");
        mixtape.addActionListener(event -> changeMode(false));
        singles.addActionListener(event -> changeMode(true));

        Ui.onChange(cover, text -> edit(() -> {
            row.coverPath = text.strip();
            coverChanged();
        }));
        FileDrop.accept(cover, files -> cover.setText(files.get(0).getPath()));
        JPanel coverRow = new JPanel(new BorderLayout(6, 0));
        makeTextures = Ui.button("Make textures", "Make the pictures of the items from the cover",
                event -> window.makeTextures(row, false));
        automaticTextures = Ui.checkBox("Automatically", "Make the textures whenever a cover is chosen",
                on -> edit(() -> window.project().automaticTextures = on));
        coverRow.add(cover, BorderLayout.CENTER);
        coverRow.add(Ui.row(Ui.button("Browse...", null, event -> {
            String path = window.dialogs().image("Choose the cover");
            if (path != null) {
                cover.setText(path);
            }
        }), makeTextures, automaticTextures), BorderLayout.EAST);

        JPanel media = Ui.row();
        for (MediaKind kind : MediaKind.values()) {
            JCheckBox enabledBox = Ui.checkBox(kind.label, "Export this row on " + kind.label, on -> edit(() -> {
                row.enabled.put(kind, on);
                updateState();
                pictures().refresh();
                window.makeMissingTextures(row);
            }));
            JCheckBox splitBox = Ui.checkBox("split A/B",
                    "One item for each side, instead of one that plays both", on -> edit(() -> {
                        row.split.put(kind, on);
                        updateState();
                    }));
            enabled.put(kind, enabledBox);
            split.put(kind, splitBox);
            JPanel group = Ui.row(enabledBox, splitBox);
            group.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 20));
            Ui.append(media, group);
        }

        JPanel priceRow = new JPanel(new BorderLayout());
        priceRow.add(prices, BorderLayout.WEST);
        priceRow.add(singlesPriceHint, BorderLayout.CENTER);

        Ui.Form form = new Ui.Form();
        form.add("Name", name);
        form.add("Type", Ui.row(mixtape, singles));
        form.add("Cover", coverRow);
        form.add("Media", media);
        form.add("Shop price", priceRow);
        coverPreview.setPreferredSize(new Dimension(Thumbnails.SIZE + 16, Thumbnails.SIZE));
        coverPreview.setHorizontalAlignment(JLabel.CENTER);
        JPanel top = new JPanel(new BorderLayout());
        top.add(form, BorderLayout.CENTER);
        top.add(coverPreview, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        sideA = new SongTable("A side", false, "To B", this::addToB, this);
        sideB = new SongTable("B side", false, "To A", this::addToA, this);
        singleSongs = new SongTable("Songs", true, null, null, this);
        JPanel sides = new JPanel(new GridLayout(1, 2, 12, 0));
        sides.add(sideA);
        sides.add(sideB);
        songs.add(sides, "sides");
        songs.add(singleSongs, "singles");
        pictures = new PicturePanel(window);
        JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, songs, pictures);
        splitPane.setResizeWeight(0.5);
        splitPane.setDividerSize(8);
        add(splitPane, BorderLayout.CENTER);
    }

    void show(MediaRow row) {
        this.row = row;
        updating = true;
        name.setText(row.name);
        cover.setText(row.coverPath);
        automaticTextures.setSelected(window.project().automaticTextures);
        mixtape.setSelected(!row.singles);
        singles.setSelected(row.singles);
        for (MediaKind kind : MediaKind.values()) {
            enabled.get(kind).setSelected(row.isEnabled(kind));
            split.get(kind).setSelected(row.split.get(kind));
        }
        priceA.field.setText(Ui.formatPrice(row.priceA));
        priceB.field.setText(Ui.formatPrice(row.priceB));
        priceFull.field.setText(Ui.formatPrice(row.priceFull));
        sideA.show(row.sideA);
        sideB.show(row.sideB);
        singleSongs.show(row.sideA);
        songCards.show(songs, row.singles ? "singles" : "sides");
        pictures.show(row, List.of());
        updating = false;
        updateState();
    }

    /** Takes over what is still being typed. */
    void stopEditing() {
        sideA.stopEditing();
        sideB.stopEditing();
        singleSongs.stopEditing();
    }

    void picturesChanged() {
        pictures.refresh();
        updateState();
    }

    private PicturePanel pictures() {
        return pictures;
    }

    private void edit(Runnable change) {
        if (!updating) {
            change.run();
            window.changed();
        }
    }

    /** Updates everything that depends on other fields. */
    private void updateState() {
        boolean hasCover = Assets.isFile(row.coverPath);
        coverPreview.setIcon(hasCover ? window.thumbnails().get(row.coverPath, this::updateState) : null);
        makeTextures.setEnabled(hasCover);
        cover.putClientProperty("JComponent.outline", row.coverPath.isEmpty() || hasCover ? null : "error");
        prices.setVisible(!row.singles);
        singlesPriceHint.setVisible(row.singles);

        List<MediaKind> onSides = new ArrayList<>();
        List<MediaKind> onFull = new ArrayList<>();
        boolean noSongs = row.sideA.isEmpty() && row.sideB.isEmpty();
        boolean oneSide = !noSongs && (row.sideA.isEmpty() || row.sideB.isEmpty());
        for (MediaKind kind : MediaKind.values()) {
            split.get(kind).setVisible(!row.singles);
            split.get(kind).setEnabled(row.isEnabled(kind) && !oneSide);
            if (row.isEnabled(kind)) {
                (oneSide || row.split.get(kind) ? onSides : onFull).add(kind);
            }
        }
        priceA.showMedia(noSongs || !row.sideA.isEmpty() ? onSides : List.of());
        priceB.showMedia(noSongs || !row.sideB.isEmpty() ? onSides : List.of());
        priceFull.showMedia(onFull);
    }

    private void changeMode(boolean toSingles) {
        if (row.singles == toSingles) {
            return;
        }
        stopEditing();
        if (toSingles) {
            if (!row.sideB.isEmpty() && JOptionPane.showConfirmDialog(window,
                    "The songs of both sides will be put on one list. Continue?", "Singles",
                    JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
                mixtape.setSelected(true);
                return;
            }
            RowModes.toSingles(window.project(), row, window.catalog());
        } else {
            RowModes.toMixtape(row);
        }
        show(row);
        window.rowChanged();
        window.changed();
        window.makeMissingTextures(row);
    }

    private void coverChanged() {
        updateState();
        pictures.refresh();
        if (window.project().automaticTextures && Assets.isFile(row.coverPath)) {
            window.makeTextures(row, false);
        }
    }

    // ---------------------------------------------------------------- songs

    private void addToA(List<Track> tracks) {
        sideA.addTracks(tracks);
    }

    private void addToB(List<Track> tracks) {
        sideB.addTracks(tracks);
    }

    @Override
    public void songsChanged() {
        updateState();
        window.rowChanged();
        window.changed();
    }

    @Override
    public void songsSelected() {
        if (row != null && row.singles) {
            pictures.show(row, singleSongs.selection());
        }
    }

    @Override
    public void songsAdded(List<Track> tracks, Runnable updated) {
        if (row.singles) {
            tracks.forEach(track -> RowModes.chooseRandomPictures(window.project(), track, window.catalog()));
            pictures.show(row, singleSongs.selection());
        }
        window.readDurations(tracks, updated);
        window.changed();
    }

    @Override
    public List<File> chooseSongs() {
        return window.dialogs().songs();
    }

    /** A price field that says which items it is for. */
    private final class PriceInput extends JPanel {
        final JTextField field = Ui.priceField();
        private final String title;
        private final JLabel label = new JLabel();

        PriceInput(String title, BiConsumer<MediaRow, Integer> setter) {
            super(new BorderLayout(6, 0));
            this.title = title;
            setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 14));
            add(label, BorderLayout.WEST);
            add(field, BorderLayout.CENTER);
            Ui.onChange(field, text -> edit(() -> setter.accept(row, Ui.parsePrice(text))));
        }

        void showMedia(List<MediaKind> media) {
            String names = media.stream().map(kind -> kind.label).collect(Collectors.joining(", "));
            label.setText(title + (names.isEmpty() ? "" : " (" + names + ")"));
            label.setEnabled(!media.isEmpty());
            field.setEnabled(!media.isEmpty());
            field.setToolTipText(media.isEmpty() ? "No item of this row plays this" : "Leave it empty to not sell it");
        }
    }
}
