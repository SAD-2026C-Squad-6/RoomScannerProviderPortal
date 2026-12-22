package shrinejar.roomscanner_catalogueservice.shared.web;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;

import com.fasterxml.jackson.annotation.JsonInclude;

import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;

/**
 * Body of every error reply, as in the API contract. "current" is an addition the contract does not have yet:
 * the record's latest data on a conflict, left out of every other reply.
 */
public record ApiError(
    String code,
    String message,
    List<Detail> details,
    @JsonInclude(JsonInclude.Include.NON_NULL) Object current) {

    public record Detail(String field, String issue) {}

    public static ApiError of(ErrorCode code, String message, Map<String, FieldError> errors) {
        return of(code, message, errors, null);
    }

    public static ApiError of(ErrorCode code, String message, Map<String, FieldError> errors, Object current) {
        List<Detail> details = errors.entrySet().stream()
            .map(error -> new Detail(error.getKey(), error.getValue().message()))
            .toList();
        return new ApiError(code.code(), message, details, current);
    }

    public static ResponseEntity<ApiError> response(ErrorCode code, String message) {
        return response(code, message, Map.of());
    }

    public static ResponseEntity<ApiError> response(ErrorCode code, String message, Map<String, FieldError> errors) {
        return response(code, message, errors, null);
    }

    public static ResponseEntity<ApiError> response(ErrorCode code, String message, Map<String, FieldError> errors, Object current) {
        return ResponseEntity.status(code.status()).body(of(code, message, errors, current));
    }
}
