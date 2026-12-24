package shrinejar.roomscanner_bookingservice.sellable;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_bookingservice.sellable.RoomEvents.Discount;
import shrinejar.roomscanner_bookingservice.sellable.RoomEvents.Money;
import shrinejar.roomscanner_bookingservice.sellable.RoomEvents.RoomArchiveRequested;
import shrinejar.roomscanner_bookingservice.sellable.RoomEvents.RoomClosed;
import shrinejar.roomscanner_bookingservice.sellable.RoomEvents.RoomCreated;
import shrinejar.roomscanner_bookingservice.sellable.RoomEvents.RoomPrice;
import shrinejar.roomscanner_bookingservice.sellable.RoomEvents.RoomSellable;

@Service
public class SellableService {

	private static final Logger log = LoggerFactory.getLogger(SellableService.class);

	/** Published, inside the closing transaction, when a room goes off sale; BookingService declines its waiting requests. */
	public record RoomOffSale(String roomId) {}

	private final SellableRoomRepository rooms;
	private final DiscountPackageRepository packages;
	private final ApplicationEventPublisher events;
	private final Clock clock;
	private final ZoneId zone;

	SellableService(SellableRoomRepository rooms, DiscountPackageRepository packages, ApplicationEventPublisher events, Clock clock,
			@Value("${booking.zone}") String zone) {
		this.rooms = rooms;
		this.packages = packages;
		this.events = events;
		this.clock = clock;
		this.zone = ZoneId.of(zone);
	}

	/**
	 * Stores the price Catalogue forwarded and accepts the room for sale. A repeated message keeps the stored values and
	 * is answered again.
	 * shortcut: Catalogue does not send the room name, so bookings show a label made from the room ID; add name to
	 * room.created (and an event for renames) before providers use this.
	 */
	@Transactional
	RoomSellable roomCreated(RoomCreated event) {
		var now = clock.instant();
		var room = rooms.findById(event.roomId()).orElseGet(() -> rooms.save(new SellableRoom(event.roomId(),
				event.providerId(), event.nightlyPrice(), event.currency(), event.startingQuantity(),
				event.packageId(), now)));
		if (room.name == null) {
			room.name = event.name() != null ? event.name() : "Room " + event.roomId().substring(0, Math.min(8, event.roomId().length()));
			room.branchId = event.branchId();
		}
		return new RoomSellable(room.roomId, true, null);
	}

	/** The room's price and the running package it is on. */
	public RoomPrice snapshot(SellableRoom room) {
		return new RoomPrice(new Money(room.nightlyAmount, room.currency), room.baseQuantity,
				discountFor(room), clock.instant());
	}

	/**
	 * Takes the room off sale (Research Board C7 step 4): in this one transaction the room is closed and every request
	 * still waiting for it is declined and refunded (BookingService hears RoomOffSale). Confirmed stays are kept: they
	 * stay valid until they end. A repeat finds nothing left to decline.
	 */
	@Transactional
	RoomClosed archiveRequested(RoomArchiveRequested event) {
		rooms.findById(event.roomId()).filter(room -> !room.closed).ifPresent(room -> {
			room.closed = true;
			room.updatedAt = clock.instant();
			rooms.touch(room.roomId);
			events.publishEvent(new RoomOffSale(room.roomId));
		});
		// The same request id comes back: Catalogue archives the room only for the request it has open. A request
		// sent again (no answer reached Catalogue) finds the room already closed, changes nothing and is answered again.
		return new RoomClosed(event.roomId(), event.requestId(), clock.instant());
	}

	/**
	 * Prices a stay: the room's package takes its percentage off when the stay's check-in day, length and
	 * guest suit it. premium is true only when the Customer Portal says the guest is a Premium member.
	 */
	@Transactional(readOnly = true)
	public Quote quote(SellableRoom room, LocalDate checkIn, int nights, int quantity, boolean premium) {
		long subtotal = room.nightlyAmount * nights * quantity;
		var p = runningPackage(room);
		long off = p == null || !p.covers(checkIn, nights, premium) ? 0
				: BigDecimal.valueOf(subtotal).multiply(BigDecimal.valueOf(p.percentOff))
						.divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).longValue();
		return new Quote(new Money(room.nightlyAmount, room.currency), off > 0 ? p.name : null, off,
				new Money(subtotal - off, room.currency));
	}

	/** Only the room's own provider's package counts, and only until it is cancelled. */
	private DiscountPackage runningPackage(SellableRoom room) {
		if (room.packageId == null) return null;
		var found = packages.findByIdAndProviderId(room.packageId, room.providerId).filter(DiscountPackage::running);
		if (found.isEmpty()) {
			log.warn("Room {} names package {}, which is not a running package of its provider", room.roomId, room.packageId);
			return null;
		}
		return found.get();
	}

	/** Catalogue's snapshot of the package; effectiveUntil is the end of its last check-in day. */
	private Discount discountFor(SellableRoom room) {
		var p = runningPackage(room);
		if (p == null) return null;
		var until = p.endsOn == null ? null : p.endsOn.plusDays(1).atStartOfDay(zone).toInstant();
		return new Discount(p.id, p.name, "PERCENT", BigDecimal.valueOf(p.percentOff), null, until);
	}
}
