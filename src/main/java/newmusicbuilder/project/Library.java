package newmusicbuilder.project;

import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import java.util.function.BooleanSupplier;
import newmusicbuilder.audio.AudioFiles;
import newmusicbuilder.export.Names;

/**
 * Folders and single songs that songs are picked from. The library belongs to the program and not to a
 * project. It only knows where the files are, and never changes them.
 */
public final class Library {
    /**
     * A folder or a song.
     *
     * @param missing true when a path of the library does not exist (any more)
     * @param children folders before songs, both in name order
     */
    public record Entry(Path path, boolean folder, boolean missing, List<Entry> children) {
        private static final Comparator<Entry> ORDER = Comparator.comparing((Entry entry) -> !entry.folder)
                .thenComparing(Entry::name, NaturalOrder.COMPARATOR);

        public String name() {
            // The root of a drive has no name.
            String name = path.getFileName() == null ? path.toString() : path.getFileName().toString();
            return folder ? name : Names.stem(name);
        }

        public int songCount() {
            return folder ? children.stream().mapToInt(Entry::songCount).sum() : missing ? 0 : 1;
        }
    }

    private final List<Path> paths = new ArrayList<>();

    public List<Path> paths() {
        return List.copyOf(paths);
    }

    /**
     * Adds folders and songs. Other files are ignored, and so is what the library contains already.
     *
     * @return false when nothing has changed
     */
    public boolean add(List<Path> added) {
        boolean changed = false;
        for (Path path : added) {
            Path clean = path.toAbsolutePath().normalize();
            boolean usable = Files.isDirectory(clean) || AudioFiles.isSupported(clean.toString());
            if (usable && paths.stream().noneMatch(clean::startsWith)) {
                paths.removeIf(old -> old.startsWith(clean));
                paths.add(clean);
                changed = true;
            }
        }
        return changed;
    }

    /** Adds a path from the last start, even if it does not exist now. */
    void restore(String path) {
        try {
            paths.add(Path.of(path));
        } catch (InvalidPathException e) {
            // It is from another system.
        }
    }

    public void remove(Collection<Path> removed) {
        paths.removeAll(removed);
    }

    /** Looks for songs. This can take a while. */
    public static List<Entry> scan(List<Path> paths, BooleanSupplier cancelled) {
        return paths.stream().map(path -> scan(path, cancelled)).sorted(Entry.ORDER).toList();
    }

    private static Entry scan(Path path, BooleanSupplier cancelled) {
        if (!Files.isDirectory(path)) {
            return new Entry(path, !AudioFiles.isSupported(path.toString()), !Files.isRegularFile(path), List.of());
        }
        List<Entry> result = new ArrayList<>();
        Deque<List<Entry>> open = new ArrayDeque<>(List.of(result));
        try {
            Files.walkFileTree(path, EnumSet.of(FileVisitOption.FOLLOW_LINKS), Integer.MAX_VALUE, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path folder, BasicFileAttributes attributes) {
                    open.push(new ArrayList<>());
                    return cancelled.getAsBoolean() ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    if (attributes.isRegularFile() && AudioFiles.isSupported(file.toString())) {
                        open.peek().add(new Entry(file, false, false, List.of()));
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    // Some folders may not be read, and links can lead in circles.
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path folder, IOException e) {
                    List<Entry> children = open.pop();
                    if (!children.isEmpty()) {
                        children.sort(Entry.ORDER);
                        open.peek().add(new Entry(folder, true, false, List.copyOf(children)));
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            return new Entry(path, true, true, List.of());
        }
        return result.isEmpty() ? new Entry(path, true, false, List.of()) : result.get(0);
    }
}
