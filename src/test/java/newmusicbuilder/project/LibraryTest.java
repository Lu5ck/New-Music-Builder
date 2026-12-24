package newmusicbuilder.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import newmusicbuilder.project.Library.Entry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LibraryTest {
    @TempDir
    Path temp;

    private final Library library = new Library();

    private Path file(String name) throws IOException {
        Path file = temp.resolve(name);
        Files.createDirectories(file.getParent());
        return Files.createFile(file);
    }

    private List<Entry> scan() {
        return Library.scan(library.paths(), () -> false);
    }

    private static String describe(List<Entry> entries) {
        return String.join(" ", entries.stream()
                .map(entry -> entry.name() + (entry.missing() ? "?" : "")
                        + (entry.folder() ? "[" + describe(entry.children()) + "]" : "")).toList());
    }

    @Test
    void findsSongsInFolders() throws IOException {
        for (String name : List.of("Music/10 Ten.ogg", "Music/2 Two.MP3", "Music/cover.png", "Music/Band/Album/One.flac",
                "Music/Pictures/a.png", "Single.wav")) {
            file(name);
        }
        assertTrue(library.add(List.of(temp.resolve("Single.wav"), temp.resolve("Music"))));
        List<Entry> entries = scan();
        assertEquals("Music[Band[Album[One]] 2 Two 10 Ten] Single", describe(entries));
        assertEquals(3, entries.get(0).songCount());
        assertEquals(temp.resolve("Music/2 Two.MP3"), entries.get(0).children().get(1).path());
    }

    @Test
    void containsEverythingOnlyOnce() throws IOException {
        Path song = file("Music/Band/One.ogg");
        Path other = file("Music 2/Two.ogg");
        assertFalse(library.add(List.of(file("text.txt"))));
        assertTrue(library.add(List.of(song, other)));
        assertFalse(library.add(List.of(song)));
        // The folder takes the place of the song in it, but not of a folder with a similar name.
        assertTrue(library.add(List.of(temp.resolve("Music"))));
        assertFalse(library.add(List.of(song, temp.resolve("Music/Band"), temp.resolve("Music 2/../Music"))));
        assertEquals(List.of(other, temp.resolve("Music")), library.paths());

        library.remove(List.of(other));
        assertEquals(List.of(temp.resolve("Music")), library.paths());
    }

    @Test
    void keepsWhatIsMissing() throws IOException {
        library.add(List.of(file("Music/One.ogg").getParent(), file("Two.ogg")));
        Files.delete(temp.resolve("Two.ogg"));
        Files.delete(temp.resolve("Music/One.ogg"));
        assertEquals("Music[] Two?", describe(scan()));
        Files.delete(temp.resolve("Music"));
        List<Entry> entries = scan();
        assertEquals("Music?[] Two?", describe(entries));
        assertEquals(0, entries.stream().mapToInt(Entry::songCount).sum());
    }
}
