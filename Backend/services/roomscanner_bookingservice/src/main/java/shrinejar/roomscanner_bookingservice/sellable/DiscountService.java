package shrinejar.roomscanner_bookingservice.sellable;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.PackageInput;
import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.PackageList;
import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.PackageView;
import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.RoomList;
import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.RoomView;
import shrinejar.roomscanner_bookingservice.sellable.DiscountPackage.Audience;
import shrinejar.roomscanner_bookingservice.shared.ApiError;
import shrinejar.roomscanner_bookingservice.shared.ApiException;

/**
 * The provider's discount packages and which room is on which. A package is for Premium members and lasts
 * until it is cancelled (PP-DISCOUNT-S01). Every change to what a room is on is written
 * to the read model (price:v1), where Catalogue reads it, so the room's page shows the same package.
 * Bookings already made keep the price they were quoted.
 */
@Service
class DiscountService {

	static final int MAX_NAME = 60;

	private final DiscountPackageRepository packages;
	private final SellableRoomRepository rooms;
	private final Clock clock;

	DiscountService(DiscountPackageRepository packages, SellableRoomRepository rooms, Clock clock) {
		this.packages = packages;
		this.rooms = rooms;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	PackageList list(String providerId) {
		var counts = onSale(providerId).stream().filter(r -> r.packageId != null)
				.collect(Collectors.groupingBy(r -> r.packageId, Collectors.counting()));
		return new PackageList(packages.findByProviderIdOrderByCreatedAt(providerId).stream()
				.map(p -> PackageView.of(p, counts.getOrDefault(p.id, 0L).intValue())).toList());
	}

	/** Runs from today, for any length of stay. The UTC day is never after today in Vietnam or Australia. */
	@Transactional
	PackageView create(String providerId, PackageInput input) {
		var p = new DiscountPackage(UUID.randomUUID().toString(), providerId, clock.instant());
		p.startsOn = LocalDate.ofInstant(p.createdAt, ZoneOffset.UTC);
		p.minNights = 1;
		p.audience = Audience.PREMIUM;
		apply(p, input);
		return PackageView.of(packages.save(p), 0);
	}

	/** New terms for the rooms on it; the read model gets the new name and percentage. */
	@Transactional
	PackageView update(String providerId, String packageId, PackageInput input) {
		var p = owned(providerId, packageId);
		if (!p.running()) throw cancelled();
		apply(p, input);
		var on = onPackage(providerId, packageId);
		on.forEach(this::readModelChanged);
		return PackageView.of(p, on.size());
	}

	/** The rooms on it go back to full price. Cancelling twice answers the cancelled package. */
	@Transactional
	PackageView cancel(String providerId, String packageId) {
		var p = owned(providerId, packageId);
		if (!p.running()) return PackageView.of(p, 0);
		p.cancelledAt = clock.instant();
		for (var room : rooms.findByProviderIdAndPackageId(providerId, packageId)) {
			room.packageId = null;
			room.updatedAt = clock.instant();
			if (!room.closed) readModelChanged(room);
		}
		return PackageView.of(p, 0);
	}

	@Transactional(readOnly = true)
	RoomList rooms(String providerId) {
		return new RoomList(onSale(providerId).stream().map(RoomView::of).toList());
	}

	@Transactional
	RoomView assign(String providerId, String roomId, String packageId) {
		var room = rooms.findById(roomId).filter(r -> r.providerId.equals(providerId) && !r.closed)
				.orElseThrow(() -> ApiException.notFound("Room"));
		if (packageId != null && !owned(providerId, packageId).running()) throw cancelled();
		if (!Objects.equals(room.packageId, packageId)) {
			room.packageId = packageId;
			room.updatedAt = clock.instant();
			readModelChanged(room);
		}
		return RoomView.of(room);
	}

	/** Checks the input with the design's messages, then copies it onto the package. */
	private void apply(DiscountPackage p, PackageInput in) {
		if (in == null) throw ApiException.invalid("request", "Check the input format.");
		var name = in.name() == null ? "" : in.name().strip();
		if (name.isEmpty()) throw ApiException.invalid("name", "Give the package a name.");
		if (name.length() > MAX_NAME) throw ApiException.invalid("name", "Keep the name under " + MAX_NAME + " characters.");
		if (in.percentOff() == null || in.percentOff() < 1 || in.percentOff() > 50) {
			throw ApiException.invalid("percentOff", "A whole number from 1 to 50.");
		}
		if (packages.findByProviderIdAndCancelledAtIsNullAndNameIgnoreCase(p.providerId, name).stream()
				.anyMatch(other -> !other.id.equals(p.id))) {
			throw new ApiException(HttpStatus.CONFLICT, "PACKAGE_NAME_TAKEN", "A package with this name already exists.",
					List.of(new ApiError.Detail("name", "A package with this name already exists.")));
		}
		p.name = name;
		p.percentOff = in.percentOff();
	}

	private DiscountPackage owned(String providerId, String packageId) {
		return packages.findByIdAndProviderId(packageId, providerId).orElseThrow(() -> ApiException.notFound("Package"));
	}

	private List<SellableRoom> onSale(String providerId) {
		return rooms.findByProviderIdAndClosedFalseAndNameNotNullOrderByName(providerId);
	}

	private List<SellableRoom> onPackage(String providerId, String packageId) {
		return rooms.findByProviderIdAndPackageId(providerId, packageId).stream().filter(r -> !r.closed).toList();
	}

	/** Catalogue reads the new price and package from the read model (price:v1), so no event is sent. */
	private void readModelChanged(SellableRoom room) {
		rooms.touch(room.roomId);
	}

	private static ApiException cancelled() {
		return new ApiException(HttpStatus.CONFLICT, "PACKAGE_CANCELLED", "This package was cancelled.", List.of());
	}
}
