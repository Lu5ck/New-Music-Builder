package newmusicbuilder.export;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class NamesTest {
    @Test
    void idsKeepOnlyLatinLettersAndDigits() {
        assertEquals("CafeOle", Names.exportId("Caf\u00e9 & Ol\u00e9", "x"));
        assertEquals("fallback", Names.exportId("\u591c", "fallback"));
        assertEquals("My_Pack", Names.moduleId("My_Pack!"));
        assertEquals("NewMusicPack", Names.moduleId("\u591c"));
        assertEquals(48, Names.exportId("a".repeat(80), "x").length());
    }

    @Test
    void titlesAreReadAsPathsLikeInThePythonVersion() {
        assertEquals("DCThunder", Names.exportId("AC/DC Thunder", "x"));
        assertEquals("NightDriveVol", Names.exportId("Night Drive, Vol. 2", "x"));
    }

    @Test
    void idsAreUniqueWithoutRegardToCase() {
        Set<String> used = new HashSet<>();
        assertEquals("Song", Names.uniqueSingleId("Song", used, "x"));
        assertEquals("SONG_2", Names.uniqueSingleId("SONG", used, "x"));
        assertEquals("song_3", Names.uniqueSingleId("song", used, "x"));
    }

    @Test
    void fileNamesAreValidOnWindows() {
        assertEquals("a_b_c", Names.fileComponent("a:b?c. ", "x"));
        assertEquals("x", Names.fileComponent(" ... ", "x"));
    }
}
