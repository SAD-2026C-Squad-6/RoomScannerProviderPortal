package shrinejar.roomscanner_accountservice.shared.helper;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import shrinejar.roomscanner_accountservice.shared.dto.FieldError;

/** The boundaries of each field rule; the endpoint tests cover how the results are returned. */
class FieldFormatToolsetTest {

    @ParameterizedTest
    @CsvSource({
        "+84, 0912345678,  912345678",
        "+84, 912345678,   912345678",
        "+39, 0612345678,  0612345678",     // Italy: the zero is part of the number
        "+84, 00912345678, 00912345678",    // not a real number, so left for validation to reject
        "+84, 12ab,        12ab"})
    void phoneNumberGetsOneForm(String dialCode, String number, String expected) {
        assertThat(FieldFormatToolset.normalizePhoneNumber(dialCode, number)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "+84, 912345678,",
        "+39, 0612345678,",
        "+84, 123456789,     INVALID_VALUE",
        "+65, 091234567,     INVALID_VALUE",
        "+84, 1,             INVALID_VALUE",
        "+84, 912-345-678,   INVALID_FORMAT",
        "+84, 1234567890123, INVALID_FORMAT"})
    void phoneNumberMustBeRealForItsDialingCode(String dialCode, String number, String code) {
        assertThat(codeFrom(number, (value, errors) -> FieldFormatToolset.validatePhoneNumber(dialCode, value, errors)))
            .isEqualTo(code);
    }

    @ParameterizedTest
    @CsvSource({"+84,", "84, INVALID_FORMAT", "+084, INVALID_FORMAT", "+999, UNKNOWN_VALUE"})
    void dialingCodeMustExist(String dialCode, String code) {
        assertThat(codeFrom(dialCode, FieldFormatToolset::validateDialCode)).isEqualTo(code);
    }

    @ParameterizedTest
    @ValueSource(strings = {"a@b.co", "first_last-1@mail.example.com"})
    void acceptsEmail(String email) {
        assertThat(codeFrom(email, FieldFormatToolset::validateEmail)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"john.doe@example.com", "a@b", "a@@b.com", "a b@c.com", "a@b..com"})
    void rejectsEmail(String email) {
        assertThat(codeFrom(email, FieldFormatToolset::validateEmail)).isEqualTo("INVALID_FORMAT");
    }

    @Test
    void emailMustBeShorterThan255Characters() {
        String domain = "@example.com";
        String longest = "a".repeat(254 - domain.length()) + domain;

        assertThat(codeFrom(longest, FieldFormatToolset::validateEmail)).isNull();
        assertThat(codeFrom("a" + longest, FieldFormatToolset::validateEmail)).isEqualTo("INVALID_LENGTH");
    }

    @ParameterizedTest
    @CsvSource({
        "Abcde#1x,",
        "Abcd#1x,   INVALID_LENGTH",
        "abcdef#1,  INVALID_FORMAT",    // no uppercase letter
        "Abcdefg#,  INVALID_FORMAT",    // no number
        "Abcdefg1,  INVALID_FORMAT"})   // no special character
    void passwordRules(String password, String code) {
        assertThat(codeFrom(password, FieldFormatToolset::validatePassword)).isEqualTo(code);
    }

    @Test
    void passwordLimitIsCountedInBytes() {
        assertThat(codeFrom("Ab#1" + "x".repeat(68), FieldFormatToolset::validatePassword)).isNull();
        assertThat(codeFrom("Ab#1" + "x".repeat(69), FieldFormatToolset::validatePassword)).isEqualTo("INVALID_LENGTH");
        // 39 characters, but 74 bytes
        assertThat(codeFrom("Ab#1" + "é".repeat(35), FieldFormatToolset::validatePassword)).isEqualTo("INVALID_LENGTH");
    }

    @Test
    void textFieldsHaveALengthLimit() {
        assertThat(codeFrom("c".repeat(100), FieldFormatToolset::validateCompanyName)).isNull();
        assertThat(codeFrom("c".repeat(101), FieldFormatToolset::validateCompanyName)).isEqualTo("INVALID_LENGTH");
        assertThat(codeFrom("a".repeat(255), FieldFormatToolset::validateAddress)).isNull();
        assertThat(codeFrom("a".repeat(256), FieldFormatToolset::validateAddress)).isEqualTo("INVALID_LENGTH");
    }

    @Test
    void textFieldsRejectControlCharacters() {
        assertThat(codeFrom("Ac\0me", FieldFormatToolset::validateCompanyName)).isEqualTo("INVALID_FORMAT");
        assertThat(codeFrom("1 Test\0 Street", FieldFormatToolset::validateAddress)).isEqualTo("INVALID_FORMAT");
        assertThat(codeFrom("Acme\r\nStay", FieldFormatToolset::validateCompanyName)).isEqualTo("INVALID_FORMAT");
        assertThat(codeFrom("1 Test Street\nHanoi", FieldFormatToolset::validateAddress)).isEqualTo("INVALID_FORMAT");
    }

    @Test
    void textMadeOnlyOfInvisibleSpacesCountsAsMissing() {
        // Non-breaking spaces, then a zero-width space
        assertThat(codeFrom("\u00A0\u00A0", FieldFormatToolset::validateCompanyName)).isEqualTo("REQUIRED");
        assertThat(codeFrom("\u200B", FieldFormatToolset::validateAddress)).isEqualTo("REQUIRED");
        // They are fine between visible characters
        assertThat(codeFrom("Lan\u00A0Homestay", FieldFormatToolset::validateCompanyName)).isNull();
    }

    @Test
    void everyPasswordErrorListsAllTheRules() {
        List<FieldError> errors = new ArrayList<>();
        FieldFormatToolset.validatePassword("abc", errors);
        FieldFormatToolset.validatePassword("abcdefgh", errors);

        assertThat(errors).extracting(FieldError::code).containsExactly("INVALID_LENGTH", "INVALID_FORMAT");
        assertThat(errors).extracting(FieldError::message).allSatisfy(message ->
            assertThat(message).contains("8 characters", "number", "uppercase letter", "special character"));
    }

    @ParameterizedTest
    @CsvSource({"VN,", "vn,", "ZZ, UNKNOWN_VALUE", "Vietnam, UNKNOWN_VALUE"})
    void countryMustBeAnIsoCode(String country, String code) {
        assertThat(codeFrom(country, FieldFormatToolset::validateCountry)).isEqualTo(code);
    }

    // The error code a rule reports for the value, or null when the value is accepted
    private static String codeFrom(String value, BiConsumer<String, List<FieldError>> rule) {
        List<FieldError> errors = new ArrayList<>();
        rule.accept(value, errors);
        return errors.stream().findFirst().map(FieldError::code).orElse(null);
    }
}
