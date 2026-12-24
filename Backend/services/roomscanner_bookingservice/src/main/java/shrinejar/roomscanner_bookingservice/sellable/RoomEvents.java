package shrinejar.roomscanner_bookingservice.sellable;

import java.math.BigDecimal;
import java.time.Instant;

/** Kafka message bodies (JSON). Catalogue keeps its own copy of these shapes (shared/event). */
public final class RoomEvents {

	private RoomEvents() {}

	public record Money(long amount, String currency) {}

	public record Discount(String packageId, String name, String type, BigDecimal value, String currency, Instant effectiveUntil) {}

	static final String CREATED = "room.created";
	static final String ARCHIVE_REQUESTED = "room.archive-requested";

	/** What every message on provider.catalogue.room-events carries; type says which event it is. */
	record RoomEvent(String type, String roomId, String providerId) {}

	/** room.created (from Catalogue). The price is in minor units (cents). Catalogue does not send name yet. */
	record RoomCreated(String roomId, String providerId, String branchId, String name, long nightlyPrice, String currency,
			int startingQuantity, String packageId) {}

	/** room.archive-requested (from Catalogue) */
	record RoomArchiveRequested(String roomId, String providerId, String requestId) {}

	/** provider.room.sellable (to Catalogue): accepted makes the DRAFT room ACTIVE. */
	record RoomSellable(String roomId, boolean accepted, String reason) {}

	/** provider.room.closed (to Catalogue) */
	record RoomClosed(String roomId, String requestId, Instant closedAt) {}

	/** What guests pay for the room now: its price and running package. The read model's price:v1. */
	public record RoomPrice(Money pricePerNight, int baseQuantity, Discount discount, Instant asOf) {}
}
