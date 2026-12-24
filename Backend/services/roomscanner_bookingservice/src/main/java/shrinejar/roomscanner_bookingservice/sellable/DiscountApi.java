package shrinejar.roomscanner_bookingservice.sellable;

import java.time.Instant;
import java.util.List;

import shrinejar.roomscanner_bookingservice.sellable.RoomEvents.Money;

/** Request and response bodies of the discounts API (see the OpenAPI contract). */
final class DiscountApi {

	private DiscountApi() {}

	enum PackageStatus { ACTIVE, CANCELLED }

	/** DiscountPackageInput. A boxed number so a missing one is a validation error, not a zero. */
	record PackageInput(String name, Integer percentOff) {}

	record PackageView(String packageId, String name, int percentOff, PackageStatus status, int roomCount, Instant cancelledAt) {

		static PackageView of(DiscountPackage p, int roomCount) {
			return new PackageView(p.id, p.name, p.percentOff, p.running() ? PackageStatus.ACTIVE : PackageStatus.CANCELLED,
					roomCount, p.cancelledAt);
		}
	}

	record PackageList(List<PackageView> items) {}

	record RoomView(String roomId, String roomName, String branchId, Money nightlyRate, String packageId) {

		static RoomView of(SellableRoom r) {
			return new RoomView(r.roomId, r.name, r.branchId, r.nightlyRate(), r.packageId);
		}
	}

	record RoomList(List<RoomView> items) {}

	/** AssignRoomDiscountRequest: packageId null puts the room back to full price. */
	record AssignRequest(String packageId) {}
}
