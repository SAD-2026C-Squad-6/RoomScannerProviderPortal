package shrinejar.roomscanner_bookingservice.shared;

import java.util.List;

import org.springframework.http.HttpStatus;

/** An error the API answers with, as the contract's status and code. */
public class ApiException extends RuntimeException {

	private final HttpStatus status;
	private final ApiError body;

	public ApiException(HttpStatus status, String code, String message, List<ApiError.Detail> details) {
		super(message);
		this.status = status;
		this.body = new ApiError(code, message, details);
	}

	public HttpStatus status() {
		return status;
	}

	public ApiError body() {
		return body;
	}

	public static ApiException notFound(String what) {
		return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " not found.", List.of());
	}

	public static ApiException invalid(String field, String issue) {
		return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "The request is not valid.",
				List.of(new ApiError.Detail(field, issue)));
	}
}
