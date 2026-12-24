package newmusicbuilder.project;

import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Compares numbers in names by their value, so that "2" comes before "10". */
public final class NaturalOrder {
    public static final Comparator<String> COMPARATOR = Comparator
            .comparing((String text) -> padNumbers(text), String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Comparator.naturalOrder());

    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private NaturalOrder() {}

    private static String padNumbers(String text) {
        return NUMBER.matcher(text).replaceAll(match -> Matcher.quoteReplacement(
                "0".repeat(Math.max(0, 12 - match.group().length())) + match.group()));
    }
}
