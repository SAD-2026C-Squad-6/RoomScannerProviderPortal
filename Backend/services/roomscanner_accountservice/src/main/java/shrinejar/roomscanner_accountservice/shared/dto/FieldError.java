package shrinejar.roomscanner_accountservice.shared.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

/** One problem with one field. The response uses the field name as the key, so it is not repeated inside. */
public record FieldError(
    @JsonIgnore String field,
    String code,
    String message) {}
