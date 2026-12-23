package newmusicbuilder.export;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.function.IntConsumer;
import java.util.stream.Stream;
import newmusicbuilder.AppDirs;
import newmusicbuilder.assets.Assets;
import newmusicbuilder.assets.PictureCatalog;
import newmusicbuilder.audio.AudioFiles;
import newmusicbuilder.audio.Ffmpeg;
import newmusicbuilder.export.ExportPlan.Song;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Project;
import newmusicbuilder.model.Track;

/**
 * Exports a pack into the workshop folder.
 *
 * <p>The pack is built in a separate folder first. An existing export is only replaced once the new
 * one is complete.
 */
public final class Exporter {
    /** Called from several threads. */
    public interface Listener {
        void message(String text);

        void problem(String text);

        /** @param percent progress of the whole export */
        void progress(int percent);
    }

    /**
     * @param songs songs in the pack; one that is used several times counts once
     * @param keptSongs how many of them are copies from the last export, because their files are gone
     * @param failedSongs songs that are missing in the pack because they could not be converted
     */
    public record Result(Path folder, int songs, int keptSongs, int failedSongs, int soldItems, long bytes) {}

    private final Project project;
    private final ExportPlan plan;
    private final PictureCatalog catalog;
    private final Listener listener;
    private final Ffmpeg ffmpeg = new Ffmpeg();
    private final AtomicInteger kept = new AtomicInteger();
    private volatile boolean cancelled;

    public Exporter(Project project, PictureCatalog catalog, Listener listener) {
        this.project = project;
        this.catalog = catalog;
        this.plan = ExportPlan.create(project, catalog);
        this.listener = listener;
    }

    /** What has to be fixed before the project can be exported. */
    public List<String> problems() {
        List<String> problems = new ArrayList<>();
        if (project.modName.isBlank()) {
            problems.add("Enter a mod name.");
        }
        if (project.modId.isBlank()) {
            problems.add("Enter a mod ID.");
        } else if (!project.modId.strip().matches("[^\\s,;\\\\/]+")) {
            problems.add("The mod ID may not contain spaces, commas, semicolons or slashes.");
        }
        if (project.workshopFolder.isBlank() || !isFolder(project.workshopFolder.strip())) {
            problems.add("Choose the Workshop folder.");
        }
        if (plan.albums.isEmpty()) {
            problems.add("Add at least one song.");
        }
        plan.albums.stream().filter(album -> album.media().isEmpty()).map(album -> album.row).distinct()
                .map(row -> "Turn on cassette, vinyl or CD for \"" + row.name + "\".").forEach(problems::add);
        for (MediaRow row : project.rows) {
            if (!row.coverPath.isBlank() && !Assets.isFile(row.coverPath)) {
                problems.add("The cover of \"" + row.name + "\" is missing: " + row.coverPath);
            }
        }
        if (!project.posterPath.isBlank() && !Assets.isFile(project.posterPath.strip())) {
            problems.add("The poster is missing: " + project.posterPath);
        }
        return problems;
    }

    /**
     * The songs that would be left out: their files are gone, and the last export has no copy that is
     * known to be theirs. Ask before running the export, because it replaces the old pack.
     */
    public List<Track> missingSongs() {
        PreviousAudio previous = previousAudio();
        return plan.distinctSongs().stream().map(Song::track)
                .filter(track -> !Assets.isFile(track.sourcePath) && findCopy(track, previous) == null).toList();
    }

    private PreviousAudio previousAudio() {
        return new PreviousAudio(AppDirs.state(), new PackWriter(plan, catalog, targetFolder()).soundFolder());
    }

    private static PreviousAudio.Kept findCopy(Track track, PreviousAudio previous) {
        try {
            return track.sourcePath.isBlank() ? null : previous.findByPath(Path.of(track.sourcePath));
        } catch (InvalidPathException e) {
            return null;
        }
    }

    private static boolean isFolder(String path) {
        try {
            return Files.isDirectory(Path.of(path));
        } catch (InvalidPathException e) {
            return false;
        }
    }

    /** The folder of the pack. It is replaced if it exists. */
    public Path targetFolder() {
        return Path.of(project.workshopFolder.strip())
                .toAbsolutePath()
                .normalize()
                .resolve(Names.fileComponent(project.modName, "New Music Pack"));
    }

    public void cancel() {
        cancelled = true;
        ffmpeg.cancel();
    }

    /** @throws CancellationException after {@link #cancel}; an existing export is left alone */
    public Result run() throws IOException {
        Path target = targetFolder();
        Path stagingFolder = AppDirs.state().resolve("staging");
        deleteOldStagingFolders(stagingFolder);
        Path staging = Files.createTempDirectory(Files.createDirectories(stagingFolder), "export");
        try {
            listener.message("Writing scripts and textures...");
            PackWriter writer = new PackWriter(plan, catalog, staging);
            String workshopId = WorkshopWriter.readId(target.resolve(WorkshopWriter.FILE_NAME));
            if (!workshopId.isEmpty()) {
                listener.message("The pack keeps its Workshop ID " + workshopId);
            }
            int textures = writer.write(workshopId);
            listener.message(textures + " textures, " + plan.soldItems().size() + " shop items");
            checkCancelled();

            PreviousAudio previous = previousAudio();
            int failed = exportSongs(writer.soundFolder(), previous);
            checkCancelled();

            listener.message("Moving the pack to " + target);
            replace(staging, target);
            previous.save();
            return new Result(
                    target, plan.distinctSongs().size() - failed, kept.get(), failed, plan.soldItems().size(), size(target));
        } finally {
            tryDelete(staging);
        }
    }

    private void checkCancelled() {
        if (cancelled) {
            throw new CancellationException();
        }
    }

    // ---------------------------------------------------------------- songs

    /** @return the number of songs that failed */
    private int exportSongs(Path folder, PreviousAudio previous) throws IOException {
        List<Song> songs = List.copyOf(plan.distinctSongs());
        AtomicIntegerArray percentages = new AtomicIntegerArray(songs.size());
        AtomicInteger failed = new AtomicInteger();
        int threads = Math.min(4, Math.max(2, Runtime.getRuntime().availableProcessors() - 1));
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> tasks = new ArrayList<>();
            for (int i = 0; i < songs.size(); i++) {
                int index = i;
                Song song = songs.get(i);
                tasks.add(pool.submit(() -> {
                    checkCancelled();
                    try {
                        exportSong(song, folder, previous, percent -> report(percentages, index, percent));
                    } catch (IOException | InvalidPathException e) {
                        failed.incrementAndGet();
                        listener.problem("\"" + song.title() + "\" failed: " + e.getMessage());
                        Files.deleteIfExists(folder.resolve(song.file()));
                    }
                    report(percentages, index, 100);
                    return null;
                }));
            }
            for (Future<?> task : tasks) {
                task.get();
            }
        } catch (InterruptedException e) {
            cancel();
            throw new CancellationException();
        } catch (ExecutionException e) {
            cancel();
            if (e.getCause() instanceof CancellationException cancellation) {
                throw cancellation;
            }
            throw new IOException(e.getCause());
        } finally {
            stop(pool);
        }
        return failed.get();
    }

    /** Waits until nothing writes into the staging folder any more. */
    private static void stop(ExecutorService pool) {
        pool.shutdownNow();
        try {
            pool.awaitTermination(1, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void report(AtomicIntegerArray percentages, int index, int percent) {
        percentages.set(index, percent);
        long sum = 0;
        for (int i = 0; i < percentages.length(); i++) {
            sum += percentages.get(i);
        }
        listener.progress((int) (sum / percentages.length()));
    }

    private void exportSong(Song song, Path folder, PreviousAudio previous, IntConsumer progress)
            throws IOException {
        String sourcePath = song.track().sourcePath;
        Path source = Path.of(sourcePath);
        Path target = folder.resolve(song.file());
        if (sourcePath.isBlank() || !Files.isRegularFile(source)) {
            PreviousAudio.Kept copy = findCopy(song.track(), previous);
            if (copy == null) {
                throw new FileNotFoundException("the file is missing: " + sourcePath);
            }
            Files.createDirectories(target.getParent());
            Files.copy(copy.file(), target);
            // With the old description, the song is converted again if its file comes back with other settings.
            previous.add(copy.description(), song.file(), Files.size(target));
            kept.incrementAndGet();
            listener.message("Kept \"" + song.title() + "\" from the last export, because its file is missing: " + sourcePath);
            return;
        }
        if (!AudioFiles.isSupported(sourcePath)) {
            throw new IOException("this audio format is not supported");
        }
        Files.createDirectories(target.getParent());
        if (AudioFiles.isOgg(sourcePath) && !project.reencodeOgg) {
            Files.copy(source, target);
            previous.add(PreviousAudio.describe(source, PreviousAudio.COPIED), song.file(), Files.size(target));
            listener.message("Copied \"" + song.title() + "\"");
            return;
        }
        String description = PreviousAudio.describe(source, project.sampleRate + "|" + project.compression.name());
        Path unchanged = previous.find(description);
        if (unchanged != null) {
            Files.copy(unchanged, target);
            listener.message("Unchanged \"" + song.title() + "\"");
        } else {
            ffmpeg.convert(source, target, project.sampleRate, project.compression.vorbisQuality(),
                    AudioFiles.seconds(song.track()), progress);
            listener.message("Converted \"" + song.title() + "\" (" + formatSize(Files.size(target)) + ")");
        }
        previous.add(description, song.file(), Files.size(target));
    }

    // ---------------------------------------------------------------- folders

    /** Swaps in the new pack. If that fails, the old one is put back. */
    private void replace(Path staging, Path target) throws IOException {
        Path backup = null;
        if (Files.exists(target)) {
            backup = target.resolveSibling(target.getFileName() + ".old-" + System.currentTimeMillis());
            try {
                Files.move(target, backup);
            } catch (IOException e) {
                throw new IOException("The old export cannot be replaced. Close the game and all windows that show "
                        + target + ", then try again.", e);
            }
        }
        try {
            move(staging, target);
        } catch (IOException e) {
            delete(target);
            if (backup != null) {
                Files.move(backup, target);
            }
            throw e;
        }
        if (backup != null && !tryDelete(backup)) {
            listener.problem("The old export could not be removed completely. You can delete " + backup);
        }
    }

    private static boolean tryDelete(Path folder) {
        try {
            delete(folder);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to);
        } catch (IOException e) {
            // Folders cannot be moved to another drive.
            delete(to);
            try (Stream<Path> files = Files.walk(from)) {
                for (Path file : (Iterable<Path>) files::iterator) {
                    Files.copy(file, to.resolve(from.relativize(file).toString()));
                }
            }
        }
    }

    private static void delete(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        Files.walkFileTree(folder, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path visited, IOException e) throws IOException {
                Files.delete(visited);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** Removes what crashed exports have left behind, but not what another window is working on. */
    private static void deleteOldStagingFolders(Path parent) throws IOException {
        if (!Files.isDirectory(parent)) {
            return;
        }
        try (Stream<Path> folders = Files.list(parent)) {
            Instant limit = Instant.now().minus(Duration.ofHours(12));
            for (Path folder : (Iterable<Path>) folders::iterator) {
                if (Files.getLastModifiedTime(folder).toInstant().isBefore(limit)) {
                    tryDelete(folder);
                }
            }
        }
    }

    private static long size(Path folder) throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).mapToLong(file -> file.toFile().length()).sum();
        }
    }

    public static String formatSize(long bytes) {
        if (bytes >= 1L << 30) {
            return String.format(Locale.ROOT, "%.1f GB", bytes / (double) (1L << 30));
        }
        if (bytes >= 1 << 20) {
            return String.format(Locale.ROOT, "%.1f MB", bytes / (double) (1 << 20));
        }
        return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
    }
}
