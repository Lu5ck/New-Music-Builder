package newmusicbuilder.model;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Everything that is saved in a project file. */
public final class Project {
    public static final String DEFAULT_PARENT_MOD_ID = "NewMusic";
    public static final String DEFAULT_SHOP_MOD_ID = "KWRR_Shop";

    public String modName = "";
    public String modId = "";
    public String parentModId = DEFAULT_PARENT_MOD_ID;
    /** The mod that defines the shop; the pack has to load after it. */
    public String shopModId = DEFAULT_SHOP_MOD_ID;
    public String author = "";
    public String posterPath = "";
    public boolean writeNameOnPoster = true;
    public String workshopFolder = "";
    public int sampleRate = 44100;
    public Compression compression = Compression.MEDIUM;
    public boolean reencodeOgg;
    public boolean automaticTextures = true;
    public final List<MediaRow> rows = new ArrayList<>();
    public final Map<AppearanceKind, List<CustomImage>> customImages = new EnumMap<>(AppearanceKind.class);
    public final List<GeneratedImage> generatedImages = new ArrayList<>();

    public Project() {
        for (AppearanceKind kind : AppearanceKind.values()) {
            customImages.put(kind, new ArrayList<>());
        }
    }

    /** A project with one empty row, as shown when the program starts for the first time. */
    public static Project createDefault() {
        Project project = new Project();
        project.addRow();
        return project;
    }

    public MediaRow addRow() {
        int id = 1;
        for (MediaRow row : rows) {
            id = Math.max(id, row.id + 1);
        }
        MediaRow row = new MediaRow(id);
        row.name = "Media Mix " + id;
        rows.add(row);
        return row;
    }
}
