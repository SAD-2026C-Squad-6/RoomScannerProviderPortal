package shrinejar.roomscanner_accountservice.shared.helper;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;

import shrinejar.roomscanner_accountservice.shared.dto.FieldError;

/**
 * Cleans up and checks the account fields. Each validate method checks one field and adds the
 * problem (if any) to the list of errors, named after the field's JSON name. Shared by registration, SSO
 * registration and profile edits.
 */
public final class FieldFormatToolset {

    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9_-]+@[A-Za-z0-9_-]+(\\.[A-Za-z0-9_-]+)+$");
    private static final Pattern DIAL_CODE = Pattern.compile("^\\+[1-9]\\d{0,3}$");
    private static final Pattern PHONE_NUMBER = Pattern.compile("^\\d{1,12}$");

    private static final String PASSWORD_RULES =
        "Password must have at least 8 characters (at most 72 bytes), a number, an uppercase letter and a special character";

    private static final Set<String> COUNTRIES = Set.of(Locale.getISOCountries());
    private static final PhoneNumberUtil PHONE_UTIL = PhoneNumberUtil.getInstance();

    private FieldFormatToolset() {}

    public static String trim(String value) {
        return value == null ? null : value.trim();
    }

    public static String lower(String value) {
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }

    public static String upper(String value) {
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }

    // One form per phone (+84 0912... and +84 912... are the same); unchanged when it is not a real number
    public static String normalizePhoneNumber(String dialCode, String number) {
        if (number == null || !PHONE_NUMBER.matcher(number).matches()) {
            return number;
        }
        try {
            var parsed = PHONE_UTIL.parse(dialCode + number, null);
            return PHONE_UTIL.isValidNumber(parsed) ? PHONE_UTIL.getNationalSignificantNumber(parsed) : number;
        } catch (NumberParseException e) {
            return number;
        }
    }

    public static boolean isBlank(String value) {
        // Non-breaking and zero-width spaces look empty, but String.isBlank() does not count them
        return value == null || value.codePoints().allMatch(c ->
            Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.getType(c) == Character.FORMAT);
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

    public static void validateEmail(String email, List<FieldError> errors) {
        if (missing(email, "email", errors)) {
            return;
        }
        if (email.length() > 254) {
            errors.add(new FieldError("email", "INVALID_LENGTH", "Email must be shorter than 255 characters"));
        } else if (!EMAIL.matcher(email).matches()) {
            errors.add(new FieldError("email", "INVALID_FORMAT", "Invalid email format"));
        }
    }

    public static void validateDialCode(String dialCode, List<FieldError> errors) {
        if (missing(dialCode, "phoneDialCode", errors)) {
            return;
        }
        if (!DIAL_CODE.matcher(dialCode).matches()) {
            errors.add(new FieldError("phoneDialCode", "INVALID_FORMAT", "Dialing code is not in the correct format (eg. +84)"));
        } else if ("ZZ".equals(PHONE_UTIL.getRegionCodeForCountryCode(Integer.parseInt(dialCode.substring(1))))) {
            errors.add(new FieldError("phoneDialCode", "UNKNOWN_VALUE", "Unknown dialing code"));
        }
    }

    public static void validatePhoneNumber(String dialCode, String number, List<FieldError> errors) {
        if (missing(number, "phoneNumber", errors)) {
            return;
        }
        if (!PHONE_NUMBER.matcher(number).matches()) {
            errors.add(new FieldError("phoneNumber", "INVALID_FORMAT", "Phone number must be 1 to 12 digits"));
        } else if (!hasError(errors, "phoneDialCode")) {
            boolean real = false;
            try {
                real = PHONE_UTIL.isValidNumber(PHONE_UTIL.parse(dialCode + number, null));
            } catch (NumberParseException e) {
                // Too short to be read, so not a real number
            }
            if (!real) {
                errors.add(new FieldError("phoneNumber", "INVALID_VALUE", "Not a valid phone number for this dialing code"));
            }
        }
    }

    public static void validateCountry(String country, List<FieldError> errors) {
        if (!missing(country, "country", errors) && !COUNTRIES.contains(country.trim().toUpperCase(Locale.ROOT))) {
            errors.add(new FieldError("country", "UNKNOWN_VALUE", "Unknown country code"));
        }
    }

    public static void validateCompanyName(String companyName, List<FieldError> errors) {
        validateText(companyName, "companyName", "Company name", 100, errors);
    }

    public static void validateAddress(String address, List<FieldError> errors) {
        validateText(address, "address", "Address", 255, errors);
    }

    /** Checks the profile fields that registration and profile edits have in common. */
    public static void validateProfile(String dialCode, String phoneNumber, String country, String companyName, String address,
            List<FieldError> errors) {
        validateDialCode(dialCode, errors);
        validatePhoneNumber(dialCode, phoneNumber, errors);
        validateCountry(country, errors);
        validateCompanyName(companyName, errors);
        validateAddress(address, errors);
    }

    public static void validatePassword(String password, List<FieldError> errors) {
        if (missing(password, "password", errors)) {
            return;
        }
        if (password.length() < 8 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            // BCrypt only uses the first 72 bytes, and one non-ASCII character takes more than one byte
            errors.add(new FieldError("password", "INVALID_LENGTH", PASSWORD_RULES));
        } else if (!hasDigit(password) || !hasUppercase(password) || !hasSpecial(password)) {
            errors.add(new FieldError("password", "INVALID_FORMAT", PASSWORD_RULES));
        }
    }

    // At sign-in the rules do not matter: the password is either the right one or not
    public static void validateSignInPassword(String password, List<FieldError> errors) {
        missing(password, "password", errors);
    }

    public static void validateRepeatPassword(String password, String repeat, List<FieldError> errors) {
        if (!missing(repeat, "repeatPassword", errors) && password != null && !repeat.equals(password)) {
            errors.add(new FieldError("repeatPassword", "MISMATCH", "Passwords do not match"));
        }
    }

    private static boolean hasError(List<FieldError> errors, String field) {
        return errors.stream().anyMatch(error -> error.field().equals(field));
    }

    public static void validateToken(String token, List<FieldError> errors) {
        missing(token, "token", errors);
    }

    public static void validateRegistrationToken(String token, List<FieldError> errors) {
        missing(token, "registrationToken", errors);
    }

    private static boolean missing(String value, String field, List<FieldError> errors) {
        if (!isBlank(value)) {
            return false;
        }
        errors.add(new FieldError(field, "REQUIRED", "Required"));
        return true;
    }

    private static void validateText(String value, String field, String label, int maxLength, List<FieldError> errors) {
        if (missing(value, field, errors)) {
            return;
        }
        if (value.chars().anyMatch(Character::isISOControl)) {
            // Line breaks, tabs and NUL (the database cannot store NUL)
            errors.add(new FieldError(field, "INVALID_FORMAT", label + " contains a character that is not allowed"));
        } else if (value.trim().length() > maxLength) {
            errors.add(new FieldError(field, "INVALID_LENGTH", label + " must be at most " + maxLength + " characters"));
        }
    }
}
