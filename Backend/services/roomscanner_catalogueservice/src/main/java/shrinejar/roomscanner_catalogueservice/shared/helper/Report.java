package shrinejar.roomscanner_catalogueservice.shared.helper;

import java.util.Map;

import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;

/** Records problems found in a request. */
public final class Report {

    private Report() {}

    // Only the first problem of a field is kept
    public static void error(Map<String, FieldError> errors, String field, String code, String message) {
        errors.putIfAbsent(field, new FieldError(code, message));
    }
}
