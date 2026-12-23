package newmusicbuilder.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import java.util.function.BiConsumer;
import java.util.function.Function;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.ImageIcon;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import newmusicbuilder.AppDirs;
import newmusicbuilder.assets.Assets;
import newmusicbuilder.image.Poster;
import newmusicbuilder.model.Compression;
import newmusicbuilder.model.Project;

/** The settings of the whole mod. */
final class ModPanel extends JPanel {
    private static final int POSTER_SIZE = 256;

    private final MainWindow window;
    private final JTextField modName = field((project, text) -> project.modName = text);
    private final JTextField modId = field((project, text) -> project.modId = text);
    private final JTextField author = field((project, text) -> project.author = text);
    private final JTextField parentModId = field((project, text) -> project.parentModId = text);
    private final JTextField shopModId = field((project, text) -> project.shopModId = text);
    private final JTextField workshopFolder = field((project, text) -> project.workshopFolder = text);
    private final JTextField poster = field((project, text) -> project.posterPath = text);
    private final JCheckBox writeName = Ui.checkBox("Write the mod name on the poster", null,
            on -> edit(project -> project.writeNameOnPoster = on));
    private final JComboBox<Integer> sampleRate = new JComboBox<>(new Integer[] {32000, 44100, 48000});
    private final JComboBox<Compression> compression = new JComboBox<>(Compression.values());
    private final JCheckBox reencode = Ui.checkBox("Convert songs that are already .ogg as well",
            "Otherwise .ogg files are copied as they are", on -> edit(project -> project.reencodeOgg = on));
    private final JLabel posterPreview = new JLabel();
    private final Timer posterTimer = new Timer(300, event -> renderPoster());
    private boolean updating;

    ModPanel(MainWindow window) {
        super(new BorderLayout(16, 0));
        this.window = window;
        setBorder(BorderFactory.createEmptyBorder(12, 8, 8, 16));
        posterTimer.setRepeats(false);

        parentModId.setToolTipText("The mod that plays the music. The pack requires it.");
        shopModId.setToolTipText("The pack loads after this mod, because its shop starts with an empty list of items.");
        sampleRate.addActionListener(event -> edit(project -> project.sampleRate = (Integer) sampleRate.getSelectedItem()));
        compression.addActionListener(
                event -> edit(project -> project.compression = (Compression) compression.getSelectedItem()));
        FileDrop.accept(poster, files -> poster.setText(files.get(0).getPath()));

        Ui.Form form = new Ui.Form();
        form.add("Mod name", modName);
        form.add("Mod ID", modId);
        form.add("Author", author);
        form.add("New Music mod ID", parentModId);
        form.add("Shop mod ID", shopModId);
        form.add("Workshop folder", withButtons(workshopFolder,
                Ui.row(Ui.button("Browse...", null, event -> {
                    String path = window.dialogs().folder("Choose the Workshop folder", workshopFolder.getText());
                    if (path != null) {
                        workshopFolder.setText(path);
                    }
                }), Ui.button("Find", "Look for Zomboid/Workshop in the usual places", event -> findWorkshopFolder()))));
        form.add("Poster", withButtons(poster, Ui.row(Ui.button("Browse...", null, event -> {
            String path = window.dialogs().image("Choose the poster");
            if (path != null) {
                poster.setText(path);
            }
        }))));
        form.add("", writeName);
        form.add("Sample rate", Ui.row(sampleRate, new JLabel("Hz")));
        form.add("Compression", Ui.row(compression, new JLabel("Stronger compression makes smaller files")));
        form.add("", reencode);
        form.fillRest();
        add(form, BorderLayout.CENTER);

        posterPreview.setPreferredSize(new Dimension(POSTER_SIZE, POSTER_SIZE));
        posterPreview.setVerticalAlignment(JLabel.TOP);
        add(posterPreview, BorderLayout.EAST);
    }

    private static JPanel withButtons(JTextField field, JPanel buttons) {
        JPanel panel = new JPanel(new BorderLayout(6, 0));
        panel.add(field, BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.EAST);
        return panel;
    }

    private JTextField field(BiConsumer<Project, String> setter) {
        JTextField field = new JTextField();
        Ui.onChange(field, text -> edit(project -> {
            setter.accept(project, text);
            return null;
        }));
        return field;
    }

    private void edit(Function<Project, Object> change) {
        if (!updating) {
            change.apply(window.project());
            posterTimer.restart();
            window.changed();
        }
    }

    void show(Project project) {
        updating = true;
        modName.setText(project.modName);
        modId.setText(project.modId);
        author.setText(project.author);
        parentModId.setText(project.parentModId);
        shopModId.setText(project.shopModId);
        workshopFolder.setText(project.workshopFolder);
        poster.setText(project.posterPath);
        writeName.setSelected(project.writeNameOnPoster);
        if (((DefaultComboBoxModel<Integer>) sampleRate.getModel()).getIndexOf(project.sampleRate) < 0) {
            sampleRate.addItem(project.sampleRate);
        }
        sampleRate.setSelectedItem(project.sampleRate);
        compression.setSelectedItem(project.compression);
        reencode.setSelected(project.reencodeOgg);
        updating = false;
        renderPoster();
    }

    private void findWorkshopFolder() {
        Path folder = AppDirs.findWorkshopFolder();
        if (folder == null) {
            window.log("There is no Zomboid/Workshop folder in the usual places. Please choose it yourself.");
        } else {
            workshopFolder.setText(folder.toString());
        }
    }

    private void renderPoster() {
        Project project = window.project();
        String image = Assets.isFile(project.posterPath.strip()) ? project.posterPath.strip() : "";
        poster.putClientProperty("JComponent.outline", project.posterPath.isBlank() || !image.isEmpty() ? null : "error");
        String name = project.modName;
        boolean withName = project.writeNameOnPoster;
        new SwingWorker<BufferedImage, Void>() {
            @Override
            protected BufferedImage doInBackground() throws IOException {
                return Poster.create(image, name, withName).preview(POSTER_SIZE);
            }

            @Override
            protected void done() {
                try {
                    posterPreview.setIcon(new ImageIcon(get()));
                } catch (InterruptedException | ExecutionException e) {
                    posterPreview.setIcon(null);
                }
            }
        }.execute();
    }
}
