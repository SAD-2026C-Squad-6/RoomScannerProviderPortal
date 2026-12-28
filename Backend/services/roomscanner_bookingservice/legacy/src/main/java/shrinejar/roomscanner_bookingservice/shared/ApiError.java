package shrinejar.roomscanner_bookingservice.shared;

import java.util.List;

/** The contract's ApiError body. */
public record ApiError(String code, String message, List<Detail> details) {

	public record Detail(String field, String issue) {}
}
