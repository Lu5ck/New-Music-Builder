package newmusicbuilder.ui;

import java.awt.Component;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.filechooser.FileNameExtensionFilter;
import newmusicbuilder.audio.AudioFiles;
import newmusicbuilder.image.Images;
import newmusicbuilder.project.ProjectJson;
import newmusicbuilder.project.Session;

/** File choosers that remember the last folder. */
final class FileDialogs {
    private final Component parent;
    private final Session session;

    FileDialogs(Component parent, Session session) {
        this.parent = parent;
        this.session = session;
    }

    /** @return audio files and folders; empty when cancelled */
    List<File> songs() {
        JFileChooser chooser = chooser("Add songs", session.songFolder);
        chooser.setMultiSelectionEnabled(true);
        chooser.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
        chooser.setFileFilter(new FileNameExtensionFilter("Songs",
                AudioFiles.EXTENSIONS.stream().map(extension -> extension.substring(1)).sorted().toArray(String[]::new)));
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return List.of();
        }
        session.songFolder = chooser.getCurrentDirectory().getPath();
        return List.of(chooser.getSelectedFiles());
    }

    /** @return empty when cancelled */
    List<File> musicFolders() {
        JFileChooser chooser = chooser("Add folders to the library", session.songFolder);
        chooser.setMultiSelectionEnabled(true);
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return List.of();
        }
        session.songFolder = chooser.getCurrentDirectory().getPath();
        return List.of(chooser.getSelectedFiles());
    }

    /** @return the path, or null when cancelled */
    String image(String title) {
        JFileChooser chooser = chooser(title, session.imageFolder);
        chooser.setFileFilter(new FileNameExtensionFilter("Pictures", Images.EXTENSIONS));
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        session.imageFolder = chooser.getCurrentDirectory().getPath();
        return chooser.getSelectedFile().getPath();
    }

    String folder(String title, String current) {
        JFileChooser chooser = chooser(title, current);
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        return chooser.showOpenDialog(parent) == JFileChooser.APPROVE_OPTION ? chooser.getSelectedFile().getPath() : null;
    }

    Path openProject() {
        JFileChooser chooser = chooser("Open project", session.projectFolder);
        chooser.setFileFilter(new FileNameExtensionFilter("New Music Builder projects (*.json)", "json"));
        if (chooser.showOpenDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        session.projectFolder = chooser.getCurrentDirectory().getPath();
        return chooser.getSelectedFile().toPath();
    }

    Path saveProject(String suggestedName) {
        JFileChooser chooser = chooser("Save project", session.projectFolder);
        chooser.setFileFilter(new FileNameExtensionFilter("New Music Builder projects (*.json)", "json"));
        chooser.setSelectedFile(new File(chooser.getCurrentDirectory(), suggestedName + ProjectJson.EXTENSION));
        while (chooser.showSaveDialog(parent) == JFileChooser.APPROVE_OPTION) {
            File file = chooser.getSelectedFile();
            if (!file.getName().toLowerCase(Locale.ROOT).endsWith(".json")) {
                file = new File(file.getPath() + ProjectJson.EXTENSION);
            }
            if (!file.exists() || JOptionPane.showConfirmDialog(parent, file.getName() + " exists. Replace it?",
                    "Save project", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                session.projectFolder = chooser.getCurrentDirectory().getPath();
                return file.toPath();
            }
        }
        return null;
    }

    private static JFileChooser chooser(String title, String folder) {
        JFileChooser chooser = new JFileChooser(folder.isBlank() ? null : folder);
        chooser.setDialogTitle(title);
        return chooser;
    }
}
