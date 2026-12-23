package newmusicbuilder.ui;

import com.formdev.flatlaf.FlatClientProperties;
import java.awt.BorderLayout;
import java.awt.Component;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import newmusicbuilder.assets.Assets;
import newmusicbuilder.assets.Picture;
import newmusicbuilder.export.Names;
import newmusicbuilder.model.Appearance;
import newmusicbuilder.model.AppearanceKind;
import newmusicbuilder.model.CustomImage;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Track;

/** Chooses the pictures of the items: for the whole row, or for the selected songs of a singles row. */
final class PicturePanel extends JPanel {
    private final MainWindow window;
    private final Map<AppearanceKind, JToggleButton> kindButtons = new EnumMap<>(AppearanceKind.class);
    private final DefaultListModel<Picture> model = new DefaultListModel<>();
    private final JList<Picture> list = new JList<>(model);
    private final JCheckBox showWorld = new JCheckBox("In the world");
    private final JLabel hint = new JLabel();
    private final JButton removeButton;
    private MediaRow row;
    private List<Track> songs = List.of();
    private AppearanceKind kind = AppearanceKind.CASSETTE;
    private boolean updating;

    PicturePanel(MainWindow window) {
        super(new BorderLayout(0, 4));
        this.window = window;
        JPanel controls = Ui.row(new JLabel("Pictures"));
        ButtonGroup group = new ButtonGroup();
        for (AppearanceKind each : AppearanceKind.values()) {
            JToggleButton button = new JToggleButton(each.label);
            button.addActionListener(event -> {
                kind = each;
                refresh();
            });
            group.add(button);
            kindButtons.put(each, button);
            button.putClientProperty(FlatClientProperties.MINIMUM_WIDTH, 0);
            Ui.append(controls, button);
        }
        showWorld.setToolTipText("Show the textures of the items in the world instead of the inventory icons");
        showWorld.addActionListener(event -> list.repaint());
                removeButton = Ui.button("Remove own", "Remove the selected picture of your own from the project", event -> removeCustom());
        Ui.append(controls, showWorld,
                Ui.button("Add own...", "Add your own pictures to this list", event -> addCustom()), removeButton);
        JPanel top = new JPanel(new BorderLayout(0, 4));
        top.add(controls, BorderLayout.NORTH);
        top.add(hint, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setLayoutOrientation(JList.HORIZONTAL_WRAP);
        list.setVisibleRowCount(-1);
        list.setFixedCellWidth(Thumbnails.SIZE + 32);
        list.setFixedCellHeight(Thumbnails.SIZE + 28);
        list.setCellRenderer(new Renderer());
        list.addListSelectionListener(event -> {
            if (!updating && !event.getValueIsAdjusting() && list.getSelectedValue() != null) {
                choose(list.getSelectedValue());
            }
        });
        add(new JScrollPane(list), BorderLayout.CENTER);
    }

    /** @param songs the selected songs; only used in singles mode */
    void show(MediaRow row, List<Track> songs) {
        this.row = row;
        this.songs = songs;
        refresh();
    }

    void refresh() {
        List<AppearanceKind> kinds = new ArrayList<>();
        for (AppearanceKind each : AppearanceKind.values()) {
            boolean available = row.isEnabled(each.media) && !(row.singles && each.isContainer());
            kindButtons.get(each).setVisible(available);
            if (available) {
                kinds.add(each);
            }
        }
        if (!kinds.contains(kind) && !kinds.isEmpty()) {
            kind = kinds.get(0);
        }
        kindButtons.get(kind).setSelected(true);

        updating = true;
        model.clear();
        if (!kinds.isEmpty()) {
            model.addAll(window.catalog().available(window.project(), kind));
        }
        Appearance current = currentAppearance();
        list.setEnabled(current != null);
        if (current != null) {
            String key = window.catalog().resolve(window.project(), kind, current).key();
            for (int i = 0; i < model.size(); i++) {
                if (model.get(i).key().equals(key)) {
                    list.setSelectedIndex(i);
                    list.ensureIndexIsVisible(i);
                }
            }
        }
        updating = false;
        hint.setText(!row.singles ? "Click a picture to use it for this album."
                : songs.isEmpty() ? "Select songs above to see and change their pictures."
                : "Click a picture to use it for the " + songs.size() + " selected song(s).");
        updateRemoveButton();
    }

    private void updateRemoveButton() {
        Picture selected = list.getSelectedValue();
        removeButton.setEnabled(selected != null && selected.origin() == Picture.Origin.CUSTOM);
    }

    private Appearance currentAppearance() {
        if (!row.singles) {
            return row.appearances.get(kind);
        }
        return songs.isEmpty() ? null : songs.get(0).appearances.get(kind.media);
    }

    private void choose(Picture picture) {
        if (row.singles) {
            songs.forEach(song -> picture.applyTo(song.appearances.get(kind.media)));
        } else {
            picture.applyTo(row.appearances.get(kind));
        }
        updateRemoveButton();
        window.changed();
    }

    // ---------------------------------------------------------------- own pictures

    private void addCustom() {
        JTextField inventory = new JTextField(32);
        JTextField world = new JTextField(32);
        JTextField inventoryEmpty = new JTextField(32);
        JTextField worldEmpty = new JTextField(32);
        Ui.Form form = new Ui.Form();
        form.add("Inventory icon", pathRow(inventory));
        form.add("World texture", pathRow(world));
        if (kind.isContainer()) {
            form.add("Inventory icon, empty (optional)", pathRow(inventoryEmpty));
            form.add("World texture, empty (optional)", pathRow(worldEmpty));
        }
        while (JOptionPane.showConfirmDialog(window, form, "Add own pictures: " + kind.label,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            CustomImage image = new CustomImage();
            image.inventory = inventory.getText().strip();
            image.world = world.getText().strip();
            image.inventoryEmpty = inventoryEmpty.getText().strip();
            image.worldEmpty = worldEmpty.getText().strip();
            boolean anyEmpty = !image.inventoryEmpty.isEmpty() || !image.worldEmpty.isEmpty();
            if (!Assets.isFile(image.inventory) || !Assets.isFile(image.world)
                    || (anyEmpty && !(Assets.isFile(image.inventoryEmpty) && Assets.isFile(image.worldEmpty)))) {
                JOptionPane.showMessageDialog(window, anyEmpty
                        ? "Choose all four pictures, or leave both empty ones out."
                        : "Choose a picture for the inventory and one for the world.");
                continue;
            }
            image.dual = anyEmpty;
            image.key = "custom:" + kind.id + ":" + UUID.randomUUID().toString().replace("-", "");
            image.label = Names.stem(image.inventory);
            window.project().customImages.get(kind).add(image);
            for (Picture picture : window.catalog().available(window.project(), kind)) {
                if (picture.key().equals(image.key) && currentAppearance() != null) {
                    choose(picture);
                }
            }
            refresh();
            window.changed();
            return;
        }
    }

    private JPanel pathRow(JTextField field) {
        JPanel panel = new JPanel(new BorderLayout(6, 0));
        panel.add(field, BorderLayout.CENTER);
        panel.add(Ui.button("Browse...", null, event -> {
            String path = window.dialogs().image("Choose a picture");
            if (path != null) {
                field.setText(path);
            }
        }), BorderLayout.EAST);
        FileDrop.accept(field, files -> field.setText(files.get(0).getPath()));
        return panel;
    }

    private void removeCustom() {
        Picture selected = list.getSelectedValue();
        window.project().customImages.get(kind).removeIf(image -> image.key.equals(selected.key()));
        for (MediaRow each : window.project().rows) {
            reset(each.appearances.get(kind), selected.key());
            each.sideA.forEach(track -> track.appearances.values().forEach(picture -> reset(picture, selected.key())));
        }
        refresh();
        window.changed();
    }

    private static void reset(Appearance appearance, String key) {
        if (appearance.key.equals(key)) {
            appearance.set(new Appearance());
        }
    }

    private final class Renderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(
                JList<?> list, Object value, int index, boolean selected, boolean focused) {
            super.getListCellRendererComponent(list, value, index, selected, focused);
            Picture picture = (Picture) value;
            setText(picture.label());
            setToolTipText(picture.label() + (picture.isDual() ? ", has a separate picture when it is empty" : ""));
            setIcon(window.thumbnails().get(showWorld.isSelected() ? picture.world() : picture.inventory(), list::repaint));
            setHorizontalAlignment(CENTER);
            setHorizontalTextPosition(CENTER);
            setVerticalTextPosition(BOTTOM);
            return this;
        }
    }
}
