package newmusicbuilder.export;

import java.util.Locale;

/** Collects lines. They always end with a line feed, whatever the system uses. */
final class Text {
    private final StringBuilder text = new StringBuilder();

    Text line(String line) {
        text.append(line).append('\n');
        return this;
    }

    Text line(String format, Object... values) {
        return line(String.format(Locale.ROOT, format, values));
    }

    Text append(Object other) {
        text.append(other);
        return this;
    }

    int length() {
        return text.length();
    }

    /** Escapes a value for a string in double quotes, in Lua and in translation files. */
    static String quote(String value) {
        return '"' + value.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    @Override
    public String toString() {
        return text.toString();
    }
}
