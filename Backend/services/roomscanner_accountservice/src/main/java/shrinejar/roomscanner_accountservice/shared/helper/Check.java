package shrinejar.roomscanner_accountservice.shared.helper;

/** Yes/no questions about a piece of text. */
public final class Check {

    private Check() {}

    public static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    public static boolean hasDigit(String value) {
        return value.chars().anyMatch(Character::isDigit);
    }

    public static boolean hasUppercase(String value) {
        return value.chars().anyMatch(Character::isUpperCase);
    }

    public static boolean hasSpecial(String value) {
        return value.chars().anyMatch(c -> !Character.isLetterOrDigit(c) && !Character.isWhitespace(c));
    }
}
