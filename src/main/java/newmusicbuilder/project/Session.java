package newmusicbuilder.project;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import newmusicbuilder.AppDirs;
import newmusicbuilder.model.Project;

/** What the program remembers until the next start: the open project, recent projects and folders, and the library. */
public final class Session {
    private static final int MAX_RECENT = 10;

    public Project project = Project.createDefault();
    /** File of the open project, or null when it has not been saved yet. */
    public Path projectFile;
    public final List<String> recent = new ArrayList<>();
    public String songFolder = "";
    public String imageFolder = "";
    public String projectFolder = "";
    public final Library library = new Library();

    private static Path file() {
        return AppDirs.state().resolve("session.json");
    }

    public static Session load() {
        Session session = new Session();
        if (!Files.isRegularFile(file())) {
            return session;
        }
        try {
            JsonElement element = JsonParser.parseString(Files.readString(file()));
            if (element.isJsonObject()) {
                JsonObject json = element.getAsJsonObject();
                session.project = ProjectJson.fromJson(ProjectJson.object(json, "project"));
                String path = ProjectJson.string(json, "current_path", "");
                session.projectFile = path.isEmpty() ? null : Path.of(path);
                session.songFolder = ProjectJson.string(json, "song_folder", "");
                session.imageFolder = ProjectJson.string(json, "image_folder", "");
                session.projectFolder = ProjectJson.string(json, "project_folder", "");
                if (json.get("recent") instanceof JsonArray paths) {
                    paths.forEach(entry -> session.recent.add(entry.getAsString()));
                }
                if (json.get("library") instanceof JsonArray paths) {
                    paths.forEach(entry -> session.library.restore(entry.getAsString()));
                }
            }
        } catch (IOException | JsonParseException | IllegalStateException | IllegalArgumentException e) {
            return new Session();
        }
        return session;
    }

    public void save() throws IOException {
        JsonObject json = new JsonObject();
        json.addProperty("current_path", projectFile == null ? "" : projectFile.toString());
        json.addProperty("song_folder", songFolder);
        json.addProperty("image_folder", imageFolder);
        json.addProperty("project_folder", projectFolder);
        JsonArray paths = new JsonArray();
        recent.forEach(paths::add);
        json.add("recent", paths);
        JsonArray libraryPaths = new JsonArray();
        library.paths().forEach(path -> libraryPaths.add(path.toString()));
        json.add("library", libraryPaths);
        json.add("project", ProjectJson.toJson(project));
        ProjectJson.write(file(), json);
    }

    public void addRecent(Path path) {
        recent.remove(path.toString());
        recent.add(0, path.toString());
        while (recent.size() > MAX_RECENT) {
            recent.remove(recent.size() - 1);
        }
    }

    /** True when the project differs from its file. */
    public boolean isModified() {
        Project saved = Project.createDefault();
        if (projectFile != null) {
            try {
                saved = ProjectJson.load(projectFile);
            } catch (IOException e) {
                return true;
            }
        }
        return !ProjectJson.toJson(project).equals(ProjectJson.toJson(saved));
    }
}
