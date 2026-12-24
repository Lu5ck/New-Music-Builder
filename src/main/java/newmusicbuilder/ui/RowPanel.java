package newmusicbuilder.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.io.File;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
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
import newmusicbuilder.audio.AudioFiles;
import newmusicbuilder.model.MediaKind;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Side;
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
    private final Map<MediaKind, JTextField> prices = new EnumMap<>(MediaKind.class);
    private final JPanel albumPrices = Ui.row();
    private final JLabel singlesPriceHint = new JLabel("Set the prices of each song in the table below.");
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
        mixtape.setToolTipText("One item that plays all songs. It can have an A and a B side");
        singles.setToolTipText("Every song is an item of its own");
        mixtape.addActionListener(event -> changeMode(false));
        singles.addActionListener(event -> changeMode(true));

        Ui.onChange(cover, text -> edit(() -> {
            row.coverPath = text.strip();
            coverChanged();
        }));
        // A song that was meant for a table does not replace the cover.
        FileDrop.accept(cover, files -> files.stream().map(File::getPath).filter(path -> !AudioFiles.isSupported(path))
                .findFirst().ifPresent(cover::setText));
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
                    "Has to be flipped to hear the B side, instead of playing all songs in a row", on -> edit(() -> {
                        row.split.put(kind, on);
                        updateState();
                    }));
            enabled.put(kind, enabledBox);
            split.put(kind, splitBox);
            JPanel group = Ui.row(enabledBox, splitBox);
            group.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 20));
            Ui.append(media, group);
        }

        for (MediaKind kind : MediaKind.values()) {
            JTextField price = Ui.priceField();
            price.setToolTipText("Price of the whole album on " + kind.label + ". Leave it empty to not sell it.");
            Ui.onChange(price, text -> edit(() -> row.prices.put(kind, Ui.parsePrice(text))));
            prices.put(kind, price);
            JPanel group = Ui.row(new JLabel(kind.label), price);
            group.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 20));
            Ui.append(albumPrices, group);
        }
        JPanel priceRow = new JPanel(new BorderLayout());
        priceRow.add(albumPrices, BorderLayout.WEST);
        priceRow.add(singlesPriceHint, BorderLayout.CENTER);

        Ui.Form form = new Ui.Form();
        form.add("Name", name);
        form.add("Type", Ui.row(mixtape, singles));
        form.add("Cover", coverRow);
        form.add("Media", media);
        form.add("Shop prices", priceRow);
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
            prices.get(kind).setText(Ui.formatPrice(row.prices.get(kind)));
        }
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

    void lengthsChanged() {
        sideA.lengthsChanged();
        sideB.lengthsChanged();
        singleSongs.lengthsChanged();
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
        albumPrices.setVisible(!row.singles);
        singlesPriceHint.setVisible(row.singles);

        boolean oneSide = row.sideA.isEmpty() != row.sideB.isEmpty();
        for (MediaKind kind : MediaKind.values()) {
            split.get(kind).setVisible(!row.singles);
            split.get(kind).setEnabled(row.isEnabled(kind) && !oneSide);
            prices.get(kind).setEnabled(row.isEnabled(kind));
        }
        singleSongs.repaint();
        window.albumChanged(row);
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

    /** @param side is ignored for singles, which are all in one list */
    void addSongs(List<File> files, Side side) {
        (row.singles ? singleSongs : side == Side.A ? sideA : sideB).add(files);
    }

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
    public void songsAdded(List<Track> tracks) {
        if (row.singles) {
            tracks.forEach(track -> RowModes.chooseRandomPictures(window.project(), track, window.catalog()));
            pictures.show(row, singleSongs.selection());
        }
        window.readDurations(tracks);
        window.changed();
    }

    @Override
    public List<File> chooseSongs() {
        return window.dialogs().songs();
    }

    @Override
    public boolean isEnabled(MediaKind media) {
        return row != null && row.isEnabled(media);
    }
}
