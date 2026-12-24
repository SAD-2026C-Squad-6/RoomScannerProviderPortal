package shrinejar.roomscanner_bookingservice.shared;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Every error leaves as the contract's ApiError body. */
@RestControllerAdvice
public class ApiErrorHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiErrorHandler.class);

	@ExceptionHandler(ApiException.class)
	ResponseEntity<ApiError> api(ApiException e) {
		return ResponseEntity.status(e.status()).body(e.body());
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ApiError> invalidBody(MethodArgumentNotValidException e) {
		var details = e.getBindingResult().getFieldErrors().stream()
				.map(f -> new ApiError.Detail(f.getField(), f.getDefaultMessage()))
				.toList();
		return badRequest(details);
	}

	@ExceptionHandler({ HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
			HandlerMethodValidationException.class })
	ResponseEntity<ApiError> unreadable(Exception e) {
		return badRequest(List.of());
	}

	@ExceptionHandler(MissingRequestHeaderException.class)
	ResponseEntity<ApiError> noProvider(MissingRequestHeaderException e) {
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
				.body(new ApiError("UNAUTHORIZED", "Sign in to continue.", List.of()));
	}

	@ExceptionHandler(NoResourceFoundException.class)
	ResponseEntity<ApiError> noRoute(NoResourceFoundException e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiError("NOT_FOUND", "Not found.", List.of()));
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ApiError> unexpected(Exception e) {
		log.error("Unhandled error", e);
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
				.body(new ApiError("SERVICE_UNAVAILABLE", "Bookings are unavailable right now.", List.of()));
	}

	private static ResponseEntity<ApiError> badRequest(List<ApiError.Detail> details) {
		return ResponseEntity.badRequest().body(new ApiError("INVALID_REQUEST", "The request is not valid.", details));
	}
}
