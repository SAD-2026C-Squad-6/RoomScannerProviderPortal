package shrinejar.roomscanner_bookingservice.booking;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_bookingservice.booking.dto.BookingCounts;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingDetail;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingFilter;
import shrinejar.roomscanner_bookingservice.booking.dto.BookingSummary;
import shrinejar.roomscanner_bookingservice.booking.dto.CancelBookingRequest;
import shrinejar.roomscanner_bookingservice.booking.dto.StayStatus;
import shrinejar.roomscanner_bookingservice.shared.dto.Page;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardedId;

/** The receptionist's bookings, on the paths the website calls (frontend/src/config/endpoints.ts). */
@RestController
@RequestMapping("/api/v1")
class BookingController {

    // Set by the API Gateway from the access token
    private static final String PROVIDER_ID_HEADER = "X-Provider-Id";

    private final ReceptionInternalApi receptionInternalApi;

    BookingController(ReceptionInternalApi receptionInternalApi) {
        this.receptionInternalApi = receptionInternalApi;
    }

    @GetMapping("/bookings")
    Page<BookingSummary> listBookings(
        @RequestHeader(PROVIDER_ID_HEADER) UUID providerId,
        @RequestParam(required = false) StayStatus status,
        @RequestParam(defaultValue = "false") boolean archived,
        @RequestParam(required = false) UUID branchId,
        @RequestParam(required = false) String q,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) Integer limit) {

        return receptionInternalApi.list(
            providerId, new BookingFilter(status, archived, branchId, null, q, from, to), cursor, limit);
    }

    @GetMapping("/bookings/counts")
    BookingCounts countBookings(
        @RequestHeader(PROVIDER_ID_HEADER) UUID providerId,
        @RequestParam(required = false) UUID branchId) {

        return receptionInternalApi.count(providerId, branchId);
    }

    @GetMapping("/bookings/{bookingRef}")
    BookingDetail getBooking(@RequestHeader(PROVIDER_ID_HEADER) UUID providerId, @PathVariable ShardedId bookingRef) {
        return receptionInternalApi.get(providerId, bookingRef);
    }

    @PostMapping("/bookings/{bookingRef}/approve")
    BookingDetail approve(@RequestHeader(PROVIDER_ID_HEADER) UUID providerId, @PathVariable ShardedId bookingRef) {
        return receptionInternalApi.approve(providerId, bookingRef);
    }

    /** Declines a waiting booking too. The body may be left out. */
    @PostMapping("/bookings/{bookingRef}/cancel")
    BookingDetail cancel(
        @RequestHeader(PROVIDER_ID_HEADER) UUID providerId,
        @PathVariable ShardedId bookingRef,
        @RequestBody(required = false) CancelBookingRequest request) {

        return receptionInternalApi.cancel(providerId, bookingRef, request == null ? null : request.reason());
    }

    @PostMapping("/bookings/{bookingRef}/archive")
    BookingDetail archive(@RequestHeader(PROVIDER_ID_HEADER) UUID providerId, @PathVariable ShardedId bookingRef) {
        return receptionInternalApi.archive(providerId, bookingRef);
    }

    @PostMapping("/bookings/{bookingRef}/unarchive")
    BookingDetail unarchive(@RequestHeader(PROVIDER_ID_HEADER) UUID providerId, @PathVariable ShardedId bookingRef) {
        return receptionInternalApi.unarchive(providerId, bookingRef);
    }

    /** All bookings of one room, archived ones too, the latest stay first. */
    @GetMapping("/rooms/{roomId}/bookings")
    Page<BookingSummary> listRoomBookings(
        @RequestHeader(PROVIDER_ID_HEADER) UUID providerId,
        @PathVariable UUID roomId,
        @RequestParam(required = false) String cursor,
        @RequestParam(required = false) Integer limit) {

        return receptionInternalApi.list(providerId, BookingFilter.ofRoom(roomId), cursor, limit);
    }
}
