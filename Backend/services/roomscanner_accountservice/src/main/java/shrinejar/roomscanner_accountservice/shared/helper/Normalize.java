package shrinejar.roomscanner_accountservice.shared.helper;

import java.util.Locale;

/** Cleans up text; every method returns null for null input. */
public final class Normalize {

    private Normalize() {}

    public static String trim(String value) {
        return value == null ? null : value.trim();
    }

    public static String lower(String value) {
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }

    public static String upper(String value) {
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }
}
