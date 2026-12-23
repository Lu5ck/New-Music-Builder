package newmusicbuilder.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.AbstractAction;
import javax.swing.DefaultCellEditor;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.UIManager;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableColumnModel;
import newmusicbuilder.assets.Assets;
import newmusicbuilder.audio.AudioFiles;
import newmusicbuilder.model.MediaKind;
import newmusicbuilder.model.Track;

/** The songs of one side, or all songs of a singles row. */
final class SongTable extends JPanel {
    /** What the table needs from the window around it. */
    interface Owner {
        void songsChanged();

        void songsSelected();

        /** Fills in what is only known about new songs later on. */
        void songsAdded(List<Track> tracks, Runnable updated);

        List<File> chooseSongs();

        /** Whether the songs are exported on this medium. */
        boolean isEnabled(MediaKind media);
    }

    private enum Column {
        NUMBER("#", 34), TITLE("Title", 230), LENGTH("Length", 74), FILE("File", 170),
        CASSETTE_PRICE(MediaKind.CASSETTE), VINYL_PRICE(MediaKind.VINYL), CD_PRICE(MediaKind.CD);

        final String label;
        final int width;
        /** The medium that a price is for, or null in other columns. */
        final MediaKind media;

        Column(String label, int width) {
            this.label = label;
            this.width = width;
            this.media = null;
        }

        Column(MediaKind media) {
            this.label = media.label + " price";
            this.width = 95;
            this.media = media;
        }
    }

    private final Owner owner;
    private final List<Column> columns;
    private final Model model = new Model();
    private final JTable table = new JTable(model);
    private final JLabel heading = new JLabel();
    private final String title;
    private List<Track> tracks = new ArrayList<>();
    private Column sortedBy;
    private boolean descending;

    /** @param moveTo receives songs that go to the other side, or null when there is none */
    SongTable(String title, boolean withPrices, String moveLabel, Consumer<List<Track>> moveTo, Owner owner) {
        super(new BorderLayout(0, 4));
        this.title = title;
        this.owner = owner;
        this.columns = Arrays.stream(Column.values()).filter(c -> withPrices || c.media == null).toList();
        model.fireTableStructureChanged();

        JPanel buttons = Ui.row(heading,
                Ui.button("Add...", "Add songs or folders. You can also drop them here.", e -> add(owner.chooseSongs())),
                Ui.button("Remove", "Remove the selected songs", e -> removeSelected()),
                Ui.button("Up", "Move the selected songs up (Alt+Up)", e -> move(-1)),
                Ui.button("Down", "Move the selected songs down (Alt+Down)", e -> move(1)));
        if (moveTo != null) {
            Ui.append(buttons, Ui.button(moveLabel, "Move the selected songs to the other side", e -> {
                List<Track> selected = selection();
                removeSelected();
                moveTo.accept(selected);
            }));
        }
        if (withPrices) {
            Ui.append(buttons, Ui.button("Set prices...", "Set the shop prices of the selected songs", e -> setPrices()));
        }
        add(buttons, BorderLayout.NORTH);

        JScrollPane scroll = new JScrollPane(table);
        add(scroll, BorderLayout.CENTER);
        table.setFillsViewportHeight(true);
        table.getTableHeader().setReorderingAllowed(false);
        table.putClientProperty("terminateEditOnFocusLost", true);
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                owner.songsSelected();
            }
        });
        TableColumnModel columnModel = table.getColumnModel();
        for (int i = 0; i < columns.size(); i++) {
            Column column = columns.get(i);
            columnModel.getColumn(i).setPreferredWidth(column.width);
            columnModel.getColumn(i).setCellRenderer(new Renderer());
            if (column == Column.NUMBER || column == Column.LENGTH) {
                columnModel.getColumn(i).setMinWidth(column.width);
                columnModel.getColumn(i).setMaxWidth(column.width + 20);
            }
            if (column.media != null) {
                columnModel.getColumn(i).setCellEditor(new DefaultCellEditor(Ui.priceField()));
            }
        }
        table.getTableHeader().addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                int column = table.columnAtPoint(event.getPoint());
                if (column >= 0) {
                    sortBy(columns.get(column));
                }
            }
        });
        bind(KeyEvent.VK_DELETE, 0, this::removeSelected);
        bind(KeyEvent.VK_UP, KeyEvent.ALT_DOWN_MASK, () -> move(-1));
        bind(KeyEvent.VK_DOWN, KeyEvent.ALT_DOWN_MASK, () -> move(1));
        FileDrop.accept(this, this::add);
        FileDrop.accept(table, this::add);
        FileDrop.accept(scroll, this::add);
    }

    private void bind(int key, int modifiers, Runnable action) {
        table.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key, modifiers), action);
        table.getActionMap().put(action, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                action.run();
            }
        });
    }

    void show(List<Track> tracks) {
        stopEditing();
        this.tracks = tracks;
        sortedBy = null;
        refresh();
    }

    void refresh() {
        heading.setText(title + " (" + tracks.size() + ")");
        model.fireTableDataChanged();
    }

    /** Takes over what is being typed into a cell. */
    void stopEditing() {
        if (table.isEditing() && !table.getCellEditor().stopCellEditing()) {
            table.getCellEditor().cancelCellEditing();
        }
    }

    List<Track> selection() {
        return Arrays.stream(table.getSelectedRows()).filter(i -> i < tracks.size()).mapToObj(tracks::get).toList();
    }

    private void select(List<Track> selected) {
        table.clearSelection();
        for (int i = 0; i < tracks.size(); i++) {
            if (selected.contains(tracks.get(i))) {
                table.addRowSelectionInterval(i, i);
            }
        }
    }

    private void changed(List<Track> selected) {
        refresh();
        select(selected);
        owner.songsChanged();
    }

    // ---------------------------------------------------------------- actions

    private void add(List<File> files) {
        List<Track> added = new ArrayList<>();
        for (File file : FileDrop.expand(files)) {
            if (AudioFiles.isSupported(file.getPath())) {
                Track track = new Track();
                track.sourcePath = file.getAbsolutePath();
                String name = file.getName();
                track.title = name.substring(0, name.lastIndexOf('.'));
                added.add(track);
            }
        }
        if (added.isEmpty()) {
            if (!files.isEmpty()) {
                JOptionPane.showMessageDialog(this, "There are no songs in a supported format.");
            }
            return;
        }
        addTracks(added);
        owner.songsAdded(added, model::fireLengthsUpdated);
    }

    void addTracks(List<Track> added) {
        stopEditing();
        tracks.addAll(added);
        changed(added);
        table.scrollRectToVisible(table.getCellRect(tracks.size() - 1, 0, true));
    }

    private void removeSelected() {
        stopEditing();
        List<Track> selected = selection();
        if (!selected.isEmpty()) {
            tracks.removeAll(selected);
            changed(List.of());
        }
    }

    private void move(int direction) {
        stopEditing();
        List<Track> selected = selection();
        int[] rows = table.getSelectedRows();
        if (rows.length == 0 || rows[0] + direction < 0 || rows[rows.length - 1] + direction >= tracks.size()) {
            return;
        }
        for (int i = 0; i < rows.length; i++) {
            int row = rows[direction < 0 ? i : rows.length - 1 - i];
            Collections.swap(tracks, row, row + direction);
        }
        changed(selected);
    }

    private void sortBy(Column column) {
        stopEditing();
        Comparator<Track> order = switch (column) {
            case NUMBER -> null;
            case TITLE -> Comparator.comparing(track -> track.title, FileDrop.NATURAL_ORDER);
            case LENGTH -> Comparator.comparingInt(AudioFiles::seconds);
            case FILE -> Comparator.comparing(track -> track.sourcePath, FileDrop.NATURAL_ORDER);
            case CASSETTE_PRICE, VINYL_PRICE, CD_PRICE -> Comparator.comparing(
                    track -> track.prices.get(column.media), Comparator.nullsFirst(Comparator.naturalOrder()));
        };
        if (order == null || tracks.isEmpty()) {
            return;
        }
        descending = sortedBy == column && !descending;
        sortedBy = column;
        List<Track> selected = selection();
        tracks.sort(descending ? order.reversed() : order);
        changed(selected);
    }

    private void setPrices() {
        stopEditing();
        List<Track> selected = selection();
        if (selected.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Select the songs first. Ctrl+A selects all of them.");
            return;
        }
        Ui.Form form = new Ui.Form();
        Map<MediaKind, JTextField> fields = new EnumMap<>(MediaKind.class);
        Set<MediaKind> edited = EnumSet.noneOf(MediaKind.class);
        for (MediaKind media : MediaKind.values()) {
            JTextField field = Ui.priceField();
            Integer first = selected.get(0).prices.get(media);
            if (selected.stream().allMatch(track -> Objects.equals(track.prices.get(media), first))) {
                field.setText(Ui.formatPrice(first));
            } else {
                field.putClientProperty("JTextField.placeholderText", "different prices");
            }
            Ui.onChange(field, text -> edited.add(media));
            field.setEnabled(owner.isEnabled(media));
            fields.put(media, field);
            form.add(media.label, field);
        }
        Object[] content = {"Prices for " + selected.size() + " song(s). 0 means that it is not sold.", form};
        int answer = JOptionPane.showConfirmDialog(this, content, "Set prices", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE);
        if (answer == JOptionPane.OK_OPTION) {
            // Different prices stay as they are unless a new one was entered.
            for (MediaKind media : edited) {
                Integer price = Ui.parsePrice(fields.get(media).getText());
                selected.forEach(track -> track.prices.put(media, price));
            }
            changed(selected);
        }
    }

    // ---------------------------------------------------------------- table

    private final class Model extends AbstractTableModel {
        @Override
        public int getRowCount() {
            return tracks == null ? 0 : tracks.size();
        }

        @Override
        public int getColumnCount() {
            return columns == null ? 0 : columns.size();
        }

        @Override
        public String getColumnName(int column) {
            return columns.get(column).label;
        }

        @Override
        public Object getValueAt(int row, int column) {
            Track track = tracks.get(row);
            return switch (columns.get(column)) {
                case NUMBER -> row + 1;
                case TITLE -> track.title;
                case LENGTH -> track.duration;
                case FILE -> new File(track.sourcePath).getName();
                case CASSETTE_PRICE, VINYL_PRICE, CD_PRICE ->
                        Ui.formatPrice(track.prices.get(columns.get(column).media));
            };
        }

        @Override
        public boolean isCellEditable(int row, int column) {
            MediaKind media = columns.get(column).media;
            return columns.get(column) == Column.TITLE || (media != null && owner.isEnabled(media));
        }

        @Override
        public void setValueAt(Object value, int row, int column) {
            Track track = tracks.get(row);
            MediaKind media = columns.get(column).media;
            if (media != null) {
                track.prices.put(media, Ui.parsePrice(value.toString()));
            } else {
                track.title = value.toString().strip();
            }
            owner.songsChanged();
        }

        void fireLengthsUpdated() {
            for (int row = 0; row < tracks.size(); row++) {
                fireTableCellUpdated(row, columns.indexOf(Column.LENGTH));
            }
        }
    }

    private final class Renderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean selected, boolean focused, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            Column kind = columns.get(column);
            String path = tracks.get(row).sourcePath;
            boolean missing = kind == Column.FILE && !Assets.isFile(path);
            setToolTipText(kind == Column.FILE ? (missing ? "This file is missing: " + path : path) : null);
            if (!selected) {
                setForeground(missing ? new Color(0xE06C60) : UIManager.getColor("Table.foreground"));
            }
            boolean exported = kind.media == null || owner.isEnabled(kind.media);
            if (!exported) {
                setToolTipText(kind.media.label + " is turned off for these songs");
            }
            if (!exported || (kind.media != null && value.toString().isEmpty())) {
                if (value.toString().isEmpty()) {
                    setText("not sold");
                }
                if (!selected) {
                    setForeground(UIManager.getColor("Label.disabledForeground"));
                }
            }
            return this;
        }
    }
}
