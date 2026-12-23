package newmusicbuilder.export;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Turns names typed by the user into IDs and file names.
 *
 * <p>The IDs end up in save games, so these rules have to keep producing the same IDs as the Python
 * version. That includes its habit of reading a title as a path: everything up to the last slash and
 * everything after the last dot is ignored.
 */
public final class Names {
    private static final int MAX_ID_LENGTH = 48;
    private static final Pattern MARKS = Pattern.compile("\\p{Mn}+");
    private static final Pattern INVALID_FILE_CHARACTERS = Pattern.compile("[<>:\"/\\\\|?*\\x00-\\x1F]");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    private Names() {}

    /** The last part of a path, whichever separator it uses. */
    public static String fileName(String path) {
        if (path.length() > 1 && path.charAt(1) == ':') {
            path = path.substring(2); // a drive letter
        }
        String name = "";
        for (String part : path.split("[/\\\\]")) {
            if (!part.isEmpty() && !part.equals(".")) {
                name = part;
            }
        }
        return name;
    }

    /** The last part of a path without its extension. */
    public static String stem(String path) {
        String name = fileName(path);
        int dot = name.lastIndexOf('.');
        return dot > 0 && dot < name.length() - 1 ? name.substring(0, dot) : name;
    }

    /** The extension of a path in lower case, including the dot. */
    public static String extension(String path) {
        return fileName(path).substring(stem(path).length()).toLowerCase(Locale.ROOT);
    }

    public static String moduleId(String modId) {
        String cleaned = asciiOnly(stem(modId), "[^A-Za-z0-9_]");
        return limit(cleaned.isEmpty() ? "NewMusicPack" : cleaned);
    }

    public static String exportId(String value, String fallback) {
        String cleaned = asciiOnly(stem(value), "[^A-Za-z0-9]");
        return limit(cleaned.isEmpty() ? fallback : cleaned);
    }

    /** An ID that is not in use yet. Names without Latin letters get a suffix made from the name. */
    static String uniqueId(String value, Set<String> used, String fallback) {
        String base = exportId(value, fallback);
        String cleaned = asciiOnly(stem(value), "[^A-Za-z0-9]");
        if (!cleaned.isEmpty() && !isNumber(cleaned) && claim(used, base)) {
            return base;
        }
        String digest = sha1(stem(value)).toUpperCase(Locale.ROOT).substring(0, 6);
        for (int index = 1; ; index++) {
            String suffix = "_" + digest + (index == 1 ? "" : index);
            String candidate = base.substring(0, Math.min(base.length(), MAX_ID_LENGTH - suffix.length())) + suffix;
            if (claim(used, candidate)) {
                return candidate;
            }
        }
    }

    /** The same for single songs, which use a plain counter as suffix. */
    static String uniqueSingleId(String value, Set<String> used, String fallback) {
        String base = exportId(value, fallback);
        return withCounter(isNumber(base) ? fallback : base, used);
    }

    static String withCounter(String base, Set<String> used) {
        String candidate = base;
        for (int index = 2; !claim(used, candidate); index++) {
            candidate = base + "_" + index;
        }
        return candidate;
    }

    /** IDs become file names as well, so two of them may not differ by upper and lower case only. */
    private static boolean claim(Set<String> used, String id) {
        return used.add(id.toLowerCase(Locale.ROOT));
    }

    public static String fileComponent(String value, String fallback) {
        String cleaned = INVALID_FILE_CHARACTERS.matcher(value.strip()).replaceAll("_");
        cleaned = collapseWhitespace(cleaned.replaceAll("[ .]+$", ""));
        return cleaned.isEmpty() ? fallback : cleaned;
    }

    /** File names inside sound scripts may not contain a comma. */
    static String soundFileComponent(String value) {
        return collapseWhitespace(fileComponent(value, "").replace(",", "")).strip();
    }

    static String collapseWhitespace(String value) {
        return WHITESPACE.matcher(value).replaceAll(" ");
    }

    public static String sha1(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String asciiOnly(String value, String unwanted) {
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD);
        return MARKS.matcher(decomposed).replaceAll("").replaceAll(unwanted, "");
    }

    private static boolean isNumber(String value) {
        return value.matches("[0-9]+");
    }

    private static String limit(String value) {
        return value.substring(0, Math.min(value.length(), MAX_ID_LENGTH));
    }
}
