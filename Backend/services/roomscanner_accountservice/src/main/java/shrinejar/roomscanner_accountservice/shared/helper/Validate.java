package shrinejar.roomscanner_accountservice.shared.helper;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.google.i18n.phonenumbers.PhoneNumberUtil;

import shrinejar.roomscanner_accountservice.shared.dto.FieldError;

/**
 * Format rules for the account fields. Each method checks one field and adds the problem
 * (if any) to the errors map under the field's JSON name. Shared by registration, SSO
 * registration and profile edits.
 */
public final class Validate {

    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9_-]+@[A-Za-z0-9_-]+(\\.[A-Za-z0-9_-]+)+$");
    private static final Pattern DIAL_CODE = Pattern.compile("^\\+\\d{1,4}$");
    private static final Pattern PHONE_NUMBER = Pattern.compile("^\\d{1,12}$");

    private static final Set<String> COUNTRIES = Set.of(Locale.getISOCountries());
    private static final PhoneNumberUtil PHONE_UTIL = PhoneNumberUtil.getInstance();

    private Validate() {}

    public static void email(String email, Map<String, FieldError> errors) {
        if (missing(email, "email", errors)) {
            return;
        }
        if (email.length() > 254) {
            Report.error(errors, "email", "INVALID_LENGTH", "Email must be shorter than 255 characters");
        } else if (!EMAIL.matcher(email).matches()) {
            Report.error(errors, "email", "INVALID_FORMAT", "Invalid email format");
        }
    }

    public static void dialCode(String dialCode, Map<String, FieldError> errors) {
        if (missing(dialCode, "phoneDialCode", errors)) {
            return;
        }
        if (!DIAL_CODE.matcher(dialCode).matches()) {
            Report.error(errors, "phoneDialCode", "INVALID_FORMAT", "Dialing code is not in the correct format (eg. +84)");
        } else if ("ZZ".equals(PHONE_UTIL.getRegionCodeForCountryCode(Integer.parseInt(dialCode.substring(1))))) {
            Report.error(errors, "phoneDialCode", "UNKNOWN_VALUE", "Unknown dialing code");
        }
    }

    public static void phoneNumber(String number, Map<String, FieldError> errors) {
        if (!missing(number, "phoneNumber", errors) && !PHONE_NUMBER.matcher(number).matches()) {
            Report.error(errors, "phoneNumber", "INVALID_FORMAT", "Phone number must be 1 to 12 digits");
        }
    }

    public static void country(String country, Map<String, FieldError> errors) {
        if (!missing(country, "country", errors) && !COUNTRIES.contains(country.trim().toUpperCase(Locale.ROOT))) {
            Report.error(errors, "country", "UNKNOWN_VALUE", "Unknown country code");
        }
    }

    public static void companyName(String companyName, Map<String, FieldError> errors) {
        text(companyName, "companyName", "Company name", 100, errors);
    }

    public static void address(String address, Map<String, FieldError> errors) {
        text(address, "address", "Address", 255, errors);
    }

    public static void password(String password, Map<String, FieldError> errors) {
        if (missing(password, "password", errors)) {
            return;
        }
        if (password.length() < 8 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            // BCrypt only uses the first 72 bytes, and one non-ASCII character takes more than one byte
            Report.error(errors, "password", "INVALID_LENGTH", "Password must be at least 8 characters and at most 72 bytes");
        } else if (!Check.hasDigit(password) || !Check.hasUppercase(password) || !Check.hasSpecial(password)) {
            Report.error(errors, "password", "INVALID_FORMAT",
                    "Password needs a number, an uppercase letter and a special character");
        }
    }

    public static void repeatPassword(String password, String repeat, Map<String, FieldError> errors) {
        if (!missing(repeat, "repeatPassword", errors) && password != null && !repeat.equals(password)) {
            Report.error(errors, "repeatPassword", "MISMATCH", "Passwords do not match");
        }
    }

    // Every field is required; reports it and returns true when there is no value
    private static boolean missing(String value, String field, Map<String, FieldError> errors) {
        if (!Check.isBlank(value)) {
            return false;
        }
        Report.error(errors, field, "REQUIRED", "Required");
        return true;
    }

    // Free text with only a length limit
    private static void text(String value, String field, String label, int maxLength, Map<String, FieldError> errors) {
        if (!missing(value, field, errors) && value.trim().length() > maxLength) {
            Report.error(errors, field, "INVALID_LENGTH", label + " must be at most " + maxLength + " characters");
        }
    }
}
