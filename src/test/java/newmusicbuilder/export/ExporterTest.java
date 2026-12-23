package newmusicbuilder.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CancellationException;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import newmusicbuilder.assets.PictureCatalog;
import newmusicbuilder.audio.Ffmpeg;
import newmusicbuilder.image.CoverTextures;
import newmusicbuilder.model.AppearanceKind;
import newmusicbuilder.model.MediaKind;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Project;
import newmusicbuilder.model.Track;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs whole exports, including the conversion with ffmpeg. */
class ExporterTest {
    private static final int RATE = 8000;

    private final List<String> reported = new ArrayList<>();

    private final Exporter.Listener listener = new Exporter.Listener() {
        @Override
        public void message(String text) {}

        @Override
        public void problem(String text) {
            reported.add(text);
        }

        @Override
        public void progress(int percent) {}
    };

    @TempDir
    Path temp;

    private Project project;
    private MediaRow row;

    @BeforeEach
    void setUp() throws IOException {
        Path song = temp.resolve("song.wav");
        byte[] samples = new byte[2 * RATE * 2];
        for (int i = 0; i < samples.length / 2; i++) {
            samples[2 * i + 1] = (byte) (40 * Math.sin(i * 0.3));
        }
        AudioFormat format = new AudioFormat(RATE, 16, 1, true, false);
        AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(samples), format, samples.length / 2),
                AudioFileFormat.Type.WAVE, song.toFile());

        project = new Project();
        project.modName = "My Pack";
        project.modId = "MyPack";
        project.workshopFolder = Files.createDirectory(temp.resolve("Workshop")).toString();
        row = project.addRow();
        row.name = "Album";
        row.sideA.add(track(song));
        row.sideB.add(track(Files.copy(song, temp.resolve("other.wav"))));
    }

    private static Track track(Path file) {
        Track track = new Track();
        track.sourcePath = file.toString();
        track.title = "Song";
        return track;
    }

    @AfterEach
    void noProblemsWereReported() {
        assertEquals(List.of(), reported);
    }

    private Exporter exporter() {
        return new Exporter(project, new PictureCatalog(), listener);
    }

    /** Pictures that come with the New Music mod are not exported, those made from a cover are. */
    private void makeTextures() throws IOException {
        Path cover = temp.resolve("cover.png");
        BufferedImage image = new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB);
        image.setRGB(20, 20, 0xFF8800);
        ImageIO.write(image, "png", cover.toFile());
        row.coverPath = cover.toString();
        PictureCatalog catalog = new PictureCatalog();
        CoverTextures.apply(project, row, CoverTextures.render(row.coverPath, CoverTextures.kindsFor(row),
                CoverTextures.shell(catalog, project, row, AppearanceKind.CASSETTE),
                CoverTextures.shell(catalog, project, row, AppearanceKind.CASE), temp.resolve("textures")));
    }

    private static Set<String> files(Path folder) throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile)
                    .map(file -> folder.relativize(file).toString().replace('\\', '/')).collect(Collectors.toSet());
        }
    }

    @Test
    void writesOneModInfoAndAllMediaToCommon() throws IOException {
        row.prices.put(MediaKind.CASSETTE, 100);
        makeTextures();
        assertEquals(List.of(), exporter().problems());
        Exporter.Result result = exporter().run();
        assertEquals(2, result.songs());
        assertEquals(0, result.failedSongs());
        assertEquals(temp.resolve("Workshop/My Pack"), result.folder());

        Path mod = result.folder().resolve("Contents/mods/MyPack");
        Set<String> files = files(mod);
        assertEquals(Set.of("42/mod.info", "42/poster.png", "42/icon.png"),
                files.stream().filter(file -> !file.startsWith("common/media/")).collect(Collectors.toSet()));
        for (String folder : List.of("lua", "scripts", "sound", "textures")) {
            assertTrue(files.stream().anyMatch(file -> file.startsWith("common/media/" + folder + "/")), folder);
        }
        assertEquals(Set.of("My Pack"), Set.of(new File(project.workshopFolder).list()));

        String shop = Files.readString(mod.resolve("common/media/lua/shared/ShopXItems/Shop_Music_MyPack.lua"));
        assertTrue(shop.contains(
                "Shop.Items[\"MyPack.AlbumCassetteA\"] = {\n\ttab = Tab.SongsCassette, price = 100,\n}\n"), shop);
        assertFalse(shop.contains("AlbumCassetteB"), shop);
        assertTrue(Files.readString(mod.resolve("42/mod.info"))
                .endsWith("\nrequire=NewMusic,KWRR_Shop\nloadModAfter=NewMusic,KWRR_Shop\n"));

        List<String> songs = files.stream().filter(file -> file.endsWith(".ogg")).toList();
        assertEquals(2, songs.size());
        assertEquals("00:00:02", new Ffmpeg().duration(mod.resolve(songs.get(0))));
    }

    @Test
    void writesNoShopFileWhenNothingIsSold() throws IOException {
        Path mod = exporter().run().folder().resolve("Contents/mods/MyPack");
        assertTrue(files(mod).stream().noneMatch(file -> file.contains("ShopXItems")));
        assertTrue(Files.readString(mod.resolve("42/mod.info")).endsWith("\nrequire=NewMusic\nloadModAfter=NewMusic\n"));
    }

    @Test
    void requiresEveryModOnce() throws IOException {
        row.prices.put(MediaKind.CASSETTE, 100);
        project.parentModId = "\\NewMusic, KWRR_Shop,";
        project.shopModId = " \\KWRR_Shop";
        Path info = exporter().run().folder().resolve("Contents/mods/MyPack/42/mod.info");
        assertTrue(Files.readString(info).endsWith("\nrequire=NewMusic,KWRR_Shop\nloadModAfter=NewMusic,KWRR_Shop\n"));

        project.parentModId = "";
        project.shopModId = "";
        exporter().run();
        assertTrue(Files.readString(info).endsWith("\nauthor=\n"));
    }

    @Test
    void replacesTheOldExport() throws IOException {
        Path folder = exporter().run().folder();
        Set<String> before = files(folder);
        row.sideB.clear();
        exporter().run();
        Set<String> after = files(folder);
        assertEquals(1, after.stream().filter(file -> file.endsWith(".ogg")).count());
        assertTrue(before.size() > after.size());
    }

    @Test
    void cancellingKeepsTheOldExport() throws IOException {
        Path folder = exporter().run().folder();
        Set<String> before = files(folder);
        row.name = "Renamed";
        Exporter cancelled = exporter();
        cancelled.cancel();
        assertThrows(CancellationException.class, cancelled::run);
        assertEquals(before, files(folder));
    }

    @Test
    void listsSongsWhoseFilesAreGone() throws IOException {
        assertEquals(List.of(), exporter().missingSongs());
        Track gone = row.sideB.get(0);
        gone.sourcePath = temp.resolve("gone.wav").toString();
        assertEquals(List.of(gone), exporter().missingSongs());

        Exporter.Result result = exporter().run();
        assertEquals(1, result.songs());
        assertEquals(1, result.failedSongs());
        assertEquals(1, reported.size());
        reported.clear();
    }

    @Test
    void keepsSongsWhoseFilesAreGoneAfterAnExport() throws IOException {
        Track converted = row.sideA.get(0);
        Track copied = row.sideB.get(0);
        // An .ogg file, which is copied as it is.
        Path ogg = temp.resolve("copied.ogg");
        new Ffmpeg().convert(Path.of(converted.sourcePath), ogg, 32000, 3, 2, percent -> {});
        copied.sourcePath = ogg.toString();
        Path folder = exporter().run().folder();
        Map<String, byte[]> before = songs(folder);
        assertEquals(2, before.size());

        Files.delete(ogg);
        Path song = Path.of(converted.sourcePath);
        byte[] songBytes = Files.readAllBytes(song);
        FileTime songTime = Files.getLastModifiedTime(song);
        Files.delete(song);
        // Again and again, with other settings and names.
        project.sampleRate = 48000;
        for (String title : List.of("Song", "Other")) {
            converted.title = title;
            assertEquals(List.of(), exporter().missingSongs());
            Exporter.Result result = exporter().run();
            assertEquals(2, result.songs());
            assertEquals(2, result.keptSongs());
            Map<String, byte[]> after = songs(folder);
            assertEquals(2, after.size());
            assertTrue(after.values().stream().allMatch(
                    bytes -> before.values().stream().anyMatch(old -> Arrays.equals(old, bytes))));
        }

        // The file is back, so the new settings are used.
        Files.write(song, songBytes);
        Files.setLastModifiedTime(song, songTime);
        assertEquals(1, exporter().run().keptSongs());
        assertEquals(1, songs(folder).values().stream()
                .filter(bytes -> before.values().stream().anyMatch(old -> Arrays.equals(old, bytes))).count());

        // Nothing is left to keep when the pack is gone.
        project.modName = "Another Pack";
        assertEquals(List.of(copied), exporter().missingSongs());
    }

    @Test
    void storesSongsThatAreUsedTwiceOnlyOnce() throws IOException {
        MediaRow singles = project.addRow();
        singles.singles = true;
        singles.sideA.add(track(temp.resolve("folder/../song.wav")));
        Exporter.Result result = exporter().run();
        assertEquals(2, result.songs());
        assertEquals(2, songs(result.folder()).size());

        // A missing song is listed once, too.
        Files.delete(temp.resolve("song.wav"));
        project.modName = "Another Pack";
        assertEquals(1, exporter().missingSongs().size());
    }

    @Test
    void keepsTheWorkshopIdOfTheOldExport() throws IOException {
        Path file = exporter().run().folder().resolve("workshop.txt");
        String text = Files.readString(file);
        assertTrue(text.startsWith("version=1\nid=\ntitle=My Pack\n"), text);

        // As the game writes it on Windows.
        Files.writeString(file, "version=1\r\nid=3661434745\r\ntitle=My Pack\r\ndescription=\u00e9 ?id=1\r\n",
                StandardCharsets.ISO_8859_1);
        for (int i = 0; i < 2; i++) {
            exporter().run();
            assertEquals(text.replace("id=\n", "id=3661434745\n"), Files.readString(file));
        }
    }

    private static Map<String, byte[]> songs(Path folder) throws IOException {
        Map<String, byte[]> songs = new TreeMap<>();
        for (String file : files(folder)) {
            if (file.endsWith(".ogg")) {
                songs.put(file, Files.readAllBytes(folder.resolve(file)));
            }
        }
        return songs;
    }

    @Test
    void reportsWhatIsMissing() {
        project.modName = "";
        project.modId = "has space";
        project.workshopFolder = "";
        row.sideA.clear();
        row.sideB.clear();
        assertEquals(4, exporter().problems().size());
    }
}
