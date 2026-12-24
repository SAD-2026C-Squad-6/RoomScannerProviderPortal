package shrinejar.roomscanner_bookingservice.sellable;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A provider's discount package: a percentage off stays that check in from startsOn to endsOn (no end
 * when null), last at least minNights nights, and suit the audience. Cancelled packages are kept to list.
 */
@Entity
@Table(name = "discount_package")
class DiscountPackage {

	enum Audience { EVERYONE, PREMIUM }

	@Id
	String id;
	@Column(nullable = false)
	String providerId;
	@Column(nullable = false)
	String name;
	int percentOff;
	@Column(nullable = false)
	LocalDate startsOn;
	LocalDate endsOn;
	int minNights;
	String description;
	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	Audience audience;
	Instant cancelledAt;
	@Column(nullable = false)
	Instant createdAt;

	protected DiscountPackage() {}

	DiscountPackage(String id, String providerId, Instant createdAt) {
		this.id = id;
		this.providerId = providerId;
		this.createdAt = createdAt;
	}

	boolean running() {
		return cancelledAt == null;
	}

	/** Whether a stay checking in on checkIn for this many nights gets the discount. */
	boolean covers(LocalDate checkIn, int nights, boolean premium) {
		return running() && !checkIn.isBefore(startsOn) && (endsOn == null || !checkIn.isAfter(endsOn))
				&& nights >= minNights && (audience == Audience.EVERYONE || premium);
	}
}
