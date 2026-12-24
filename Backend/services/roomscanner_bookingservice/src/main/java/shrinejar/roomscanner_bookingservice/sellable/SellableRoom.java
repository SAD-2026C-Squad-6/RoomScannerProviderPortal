package shrinejar.roomscanner_bookingservice.sellable;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import shrinejar.roomscanner_bookingservice.sellable.RoomEvents.Money;

/**
 * A room Booking can sell: its nightly price, how many of it exist, and its discount package. Name and
 * branch are Catalogue's, copied from room.created to label bookings.
 */
@Entity
@Table(name = "sellable_room")
public class SellableRoom {

	@Id
	String roomId;
	@Column(nullable = false)
	String providerId;
	String branchId;
	String name;
	long nightlyAmount;
	@Column(nullable = false)
	String currency;
	int baseQuantity;
	String packageId;
	boolean closed;
	@Column(nullable = false)
	Instant updatedAt;
	/** Raised in the database only (SellableRoomRepository.touch); the entity never writes these two. */
	@Column(insertable = false, updatable = false)
	long readModelVersion;
	@Column(insertable = false, updatable = false)
	long publishedVersion;

	protected SellableRoom() {}

	SellableRoom(String roomId, String providerId, long nightlyAmount, String currency, int baseQuantity,
			String packageId, Instant now) {
		this.roomId = roomId;
		this.providerId = providerId;
		this.nightlyAmount = nightlyAmount;
		this.currency = currency;
		this.baseQuantity = baseQuantity;
		this.packageId = packageId;
		this.updatedAt = now;
	}

	public String roomId() {
		return roomId;
	}

	public String providerId() {
		return providerId;
	}

	public String branchId() {
		return branchId;
	}

	public String name() {
		return name;
	}

	public Money nightlyRate() {
		return new Money(nightlyAmount, currency);
	}

	public long readModelVersion() {
		return readModelVersion;
	}

	/** How many of this room exist; 0 once it is off sale. */
	public int units() {
		return closed ? 0 : baseQuantity;
	}

	public boolean closed() {
		return closed;
	}
}
