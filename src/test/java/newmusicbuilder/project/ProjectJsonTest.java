package newmusicbuilder.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import newmusicbuilder.assets.PictureCatalog;
import newmusicbuilder.model.AppearanceKind;
import newmusicbuilder.model.MediaKind;
import newmusicbuilder.model.MediaRow;
import newmusicbuilder.model.Project;
import newmusicbuilder.model.Track;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProjectJsonTest {
    @TempDir
    Path temp;

    @Test
    void keepsEverythingWhenSavedAndLoaded() throws IOException {
        Project project = Project.createDefault();
        project.modName = "\u591c";
        project.shopModId = "OtherShop";
        project.sampleRate = 48000;
        MediaRow row = project.rows.get(0);
        row.prices.put(MediaKind.VINYL, 3);
        row.prices.put(MediaKind.CD, null);
        row.split.put(MediaKind.CD, true);
        Track track = new Track();
        track.sourcePath = "a.mp3";
        track.prices.put(MediaKind.CD, 75);
        row.sideA.add(track);

        Path file = temp.resolve("test" + ProjectJson.EXTENSION);
        ProjectJson.save(project, file);
        assertFalse(ProjectJson.open(file).foreign());
        Project loaded = ProjectJson.load(file);
        assertEquals(ProjectJson.toJson(project), ProjectJson.toJson(loaded));
        MediaRow loadedRow = loaded.rows.get(0);
        assertEquals(Map.of(MediaKind.VINYL, 3), loadedRow.prices);
        assertEquals(Map.of(MediaKind.CD, 75), loadedRow.sideA.get(0).prices);
        assertTrue(loadedRow.split.get(MediaKind.CD));
        assertEquals("OtherShop", loaded.shopModId);
    }

    @Test
    void opensProjectsOfThePythonVersion() throws IOException {
        Path file = temp.resolve("old.json");
        String json = """
                {"mod_name": "Old", "mod_id": "Old", "ogg_output_folder": "music", "workshop_output_folder": "ws",
                 "sample_rate": 32000, "compression_quality": 0.35, "media_rows": [
                   {"row_id": 1, "media_name": "Album",
                    "tracks_a": [{"source_path": "one.wav", "display_label": "One", "duration": "00:00:08"}],
                    "tracks_b": [{"source_path": "two.wav", "display_label": "Two", "duration": "00:00:05"}],
                    "appearances": {"cassette": {"selected_asset_key": "cassette:7"}}}]}
                """;
        Files.writeString(file, json);
        ProjectJson.Opened opened = ProjectJson.open(file);
        assertTrue(opened.foreign());
        Project project = opened.project();
        assertEquals("ws", project.workshopFolder);
        assertEquals(32000, project.sampleRate);
        assertEquals(Project.DEFAULT_SHOP_MOD_ID, project.shopModId);
        MediaRow row = project.rows.get(0);
        assertEquals(List.of("One"), row.sideA.stream().map(track -> track.title).toList());
        assertEquals(List.of("Two"), row.sideB.stream().map(track -> track.title).toList());
        assertEquals("cassette:7", row.appearances.get(AppearanceKind.CASSETTE).key);
        assertEquals(Map.of(), row.prices);
        assertEquals(Map.of(), row.sideA.get(0).prices);

        // Unsaved work of the Python version is in a file with the project one level deeper.
        Files.writeString(file, "{\"current_path\": \"\", \"project\": " + json + ", \"text_tooltips_enabled\": true}");
        ProjectJson.Opened session = ProjectJson.open(file);
        assertTrue(session.foreign());
        assertEquals(ProjectJson.toJson(project), ProjectJson.toJson(session.project()));
    }

    @Test
    void readsThePricesOfOlderFiles() throws IOException {
        String prices = "\"price_a\": 10, \"price_b\": 20, \"price_full\": 25";
        String a = ", \"tracks_a\": [{\"source_path\": \"one.wav\"}]";
        String b = ", \"tracks_b\": [{\"source_path\": \"two.wav\"}]";
        assertEquals(25, priceOf(prices + a + b));
        assertEquals(10, priceOf(prices + a));
        assertEquals(20, priceOf(prices + b));
        assertEquals(10, priceOf("\"price_a\": 10, \"price_b\": 20" + a + b));
        assertEquals(20, priceOf("\"price_b\": 20" + a + b));
        assertNull(priceOf("\"price_full\": 25" + a));
        assertEquals(5, priceOf("\"price\": 5, " + prices + a + b));

        Files.writeString(temp.resolve("song.json"), "{\"mod_name\": \"Old\", \"media_rows\": [{\"row_mode\": \"singles\", "
                + "\"tracks_a\": [{\"source_path\": \"one.wav\", \"price\": 250}]}]}");
        assertEquals(Map.of(MediaKind.CASSETTE, 250, MediaKind.VINYL, 250, MediaKind.CD, 250),
                ProjectJson.load(temp.resolve("song.json")).rows.get(0).sideA.get(0).prices);
    }

    private Integer priceOf(String row) throws IOException {
        Path file = temp.resolve("prices.json");
        Files.writeString(file, "{\"mod_name\": \"Old\", \"media_rows\": [{" + row + "}]}");
        Map<MediaKind, Integer> prices = ProjectJson.load(file).rows.get(0).prices;
        // One price for everything becomes the price of each medium.
        assertEquals(1, Stream.of(MediaKind.values()).map(prices::get).distinct().count());
        return prices.get(MediaKind.CASSETTE);
    }

    @Test
    void listsMissingFilesOnce() throws IOException {
        Project project = Project.createDefault();
        MediaRow row = project.rows.get(0);
        Path song = Files.createFile(temp.resolve("song.mp3"));
        for (String path : List.of(song.toString(), "gone.mp3", "gone.mp3", "")) {
            Track track = new Track();
            track.sourcePath = path;
            row.sideB.add(track);
        }
        row.coverPath = "cover.png";
        assertEquals(List.of("cover.png", "gone.mp3"), List.copyOf(MissingFiles.of(project)));
    }

    @Test
    void refusesOtherFiles() throws IOException {
        Path file = temp.resolve("other.json");
        for (String text : List.of("", "[]", "{", "song", "{}", "{\"recent\": []}", "{\"project\": {}}")) {
            Files.writeString(file, text);
            assertThrows(IOException.class, () -> ProjectJson.load(file), text);
        }
    }

    @Test
    void switchingToSinglesAndBackKeepsAllSongs() {
        Project project = Project.createDefault();
        MediaRow row = project.rows.get(0);
        row.sideA.add(new Track());
        row.sideB.add(new Track());
        RowModes.toSingles(project, row, new PictureCatalog());
        assertEquals(2, row.sideA.size());
        assertTrue(row.sideB.isEmpty());
        String key = row.sideA.get(0).appearances.get(MediaKind.CD).key;
        assertFalse(key.isEmpty());
        RowModes.toMixtape(row);
        assertEquals(2, row.sideA.size());
        assertEquals(key, row.appearances.get(AppearanceKind.CD).key);
    }
}
