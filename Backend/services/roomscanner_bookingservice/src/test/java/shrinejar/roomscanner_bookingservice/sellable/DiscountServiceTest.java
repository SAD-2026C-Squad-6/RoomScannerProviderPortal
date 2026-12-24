package shrinejar.roomscanner_bookingservice.sellable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.PackageInput;
import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.PackageStatus;
import shrinejar.roomscanner_bookingservice.sellable.RoomEvents.Money;
import shrinejar.roomscanner_bookingservice.shared.ApiException;

class DiscountServiceTest {

	static final Instant NOW = Instant.parse("2026-12-13T00:00:00Z");

	DiscountPackageRepository packages = mock(DiscountPackageRepository.class);
	SellableRoomRepository rooms = mock(SellableRoomRepository.class);
	Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
	DiscountService service = new DiscountService(packages, rooms, clock);

	static PackageInput tet(String name) {
		return new PackageInput(name, 12);
	}

	static String issue(Runnable call) {
		try {
			call.run();
		} catch (ApiException e) {
			return e.body().code() + ": " + (e.body().details().isEmpty() ? e.body().message() : e.body().details().get(0).issue());
		}
		throw new AssertionError("no error");
	}

	@Test
	void createsAPackageOnNoRoom() {
		when(packages.save(any())).thenAnswer(i -> i.getArgument(0));

		var view = service.create("p1", tet("  Tet Holiday "));

		assertThat(view.name()).isEqualTo("Tet Holiday");
		assertThat(view.percentOff()).isEqualTo(12);
		assertThat(view.status()).isEqualTo(PackageStatus.ACTIVE);
		assertThat(view.roomCount()).isZero();
	}

	@Test
	void aPackageIsForPremiumMembersFromTodayUntilItIsCancelled() {
		var saved = ArgumentCaptor.forClass(DiscountPackage.class);
		when(packages.save(saved.capture())).thenAnswer(i -> i.getArgument(0));
		var id = service.create("p1", tet("Tet Holiday")).packageId();
		when(packages.findByIdAndProviderId(id, "p1")).thenReturn(Optional.of(saved.getValue()));
		var room = new SellableRoom("r1", "p1", 10_000, "USD", 4, id, NOW);
		var pricing = new SellableService(rooms, packages, mock(ApplicationEventPublisher.class), clock, "UTC");
		var today = LocalDate.of(2026, 12, 13);

		assertThat(pricing.quote(room, today, 1, 1, true).discountAmount()).isEqualTo(1_200);
		assertThat(pricing.quote(room, today, 1, 1, false).discountAmount()).isZero(); // not a Premium member
		assertThat(pricing.quote(room, today.plusYears(5), 1, 1, true).discountAmount()).isEqualTo(1_200); // no end date

		service.cancel("p1", id);
		assertThat(pricing.quote(room, today, 1, 1, true).discountAmount()).isZero();
	}

	@Test
	void rejectsInputWithTheDesignsMessages() {
		assertThat(issue(() -> service.create("p1", tet(" ")))).isEqualTo("INVALID_REQUEST: Give the package a name.");
		assertThat(issue(() -> service.create("p1", new PackageInput("A", 51))))
				.isEqualTo("INVALID_REQUEST: A whole number from 1 to 50.");
		assertThat(issue(() -> service.create("p1", new PackageInput("A", null)))).isEqualTo("INVALID_REQUEST: A whole number from 1 to 50.");
	}

	@Test
	void twoRunningPackagesCannotShareAName() {
		var existing = new DiscountPackage("pk1", "p1", NOW);
		when(packages.findByProviderIdAndCancelledAtIsNullAndNameIgnoreCase("p1", "tet holiday")).thenReturn(List.of(existing));

		assertThat(issue(() -> service.create("p1", tet("tet holiday")))).isEqualTo("PACKAGE_NAME_TAKEN: A package with this name already exists.");

		// editing the package itself keeps its name
		when(packages.findByIdAndProviderId("pk1", "p1")).thenReturn(Optional.of(existing));
		assertThat(service.update("p1", "pk1", tet("tet holiday")).name()).isEqualTo("tet holiday");
	}

	@Test
	void cancellingPutsItsRoomsBackToFullPriceInTheReadModel() {
		var p = new DiscountPackage("pk1", "p1", NOW);
		var room = new SellableRoom("r1", "p1", 850_000, "VND", 4, "pk1", NOW);
		when(packages.findByIdAndProviderId("pk1", "p1")).thenReturn(Optional.of(p));
		when(rooms.findByProviderIdAndPackageId("p1", "pk1")).thenReturn(List.of(room));

		var view = service.cancel("p1", "pk1");

		assertThat(view.status()).isEqualTo(PackageStatus.CANCELLED);
		assertThat(room.packageId).isNull();
		verify(rooms).touch("r1");   // the read model's price:v1 is written again, without the package

		// a cancelled package cannot be changed or put on a room
		assertThat(issue(() -> service.update("p1", "pk1", tet("Tet")))).startsWith("PACKAGE_CANCELLED");
		when(rooms.findById("r1")).thenReturn(Optional.of(room));
		assertThat(issue(() -> service.assign("p1", "r1", "pk1"))).startsWith("PACKAGE_CANCELLED");
	}

	@Test
	void assigningRewritesTheReadModelOnlyWhenThePackageChanges() {
		var p = new DiscountPackage("pk1", "p1", NOW);
		var room = new SellableRoom("r1", "p1", 850_000, "VND", 4, null, NOW);
		when(packages.findByIdAndProviderId("pk1", "p1")).thenReturn(Optional.of(p));
		when(rooms.findById("r1")).thenReturn(Optional.of(room));

		assertThat(service.assign("p1", "r1", "pk1").packageId()).isEqualTo("pk1");
		service.assign("p1", "r1", "pk1");
		verify(rooms).touch("r1"); // once: the second assign changed nothing

		// another provider's room is not found, and nothing changes
		assertThat(issue(() -> service.assign("other", "r1", null))).isEqualTo("NOT_FOUND: Room not found.");
		verify(rooms, times(1)).touch(anyString());
	}

	@Test
	void editingAPackageChangesItsTermsAndRewritesItsRoomsOnSale() {
		var p = new DiscountPackage("pk1", "p1", NOW);
		var onSale = new SellableRoom("r1", "p1", 12_000, "USD", 4, "pk1", NOW);
		var closed = new SellableRoom("r2", "p1", 12_000, "USD", 4, "pk1", NOW);
		closed.closed = true;
		when(packages.findByIdAndProviderId("pk1", "p1")).thenReturn(Optional.of(p));
		when(rooms.findByProviderIdAndPackageId("p1", "pk1")).thenReturn(List.of(onSale, closed));

		var view = service.update("p1", "pk1", new PackageInput("Tet", 20));

		assertThat(view.name()).isEqualTo("Tet");
		assertThat(view.percentOff()).isEqualTo(20);
		assertThat(view.roomCount()).isEqualTo(1);
		verify(rooms).touch("r1");
		verify(rooms, never()).touch("r2"); // off sale: nobody sees its price
	}

	@Test
	void listsTheProvidersPackagesAndRooms() {
		var used = new DiscountPackage("pk1", "p1", NOW);
		var unused = new DiscountPackage("pk2", "p1", NOW);
		var discounted = new SellableRoom("r1", "p1", 12_000, "USD", 4, "pk1", NOW);
		discounted.name = "Deluxe";
		var fullPrice = new SellableRoom("r2", "p1", 9_000, "USD", 2, null, NOW);
		when(packages.findByProviderIdOrderByCreatedAt("p1")).thenReturn(List.of(used, unused));
		when(rooms.findByProviderIdAndClosedFalseAndNameNotNullOrderByName("p1")).thenReturn(List.of(discounted, fullPrice));

		assertThat(service.list("p1").items()).extracting(v -> v.packageId() + ":" + v.roomCount()).containsExactly("pk1:1", "pk2:0");
		var items = service.rooms("p1").items();
		assertThat(items.get(0).roomName()).isEqualTo("Deluxe");
		assertThat(items.get(0).nightlyRate()).isEqualTo(new Money(12_000, "USD"));
		assertThat(items.get(0).packageId()).isEqualTo("pk1");
		assertThat(items.get(1).packageId()).isNull();
	}

	@Test
	void aRoomCanGoBackToNoPackage() {
		var room = new SellableRoom("r1", "p1", 12_000, "USD", 4, "pk1", NOW);
		when(rooms.findById("r1")).thenReturn(Optional.of(room));

		assertThat(service.assign("p1", "r1", null).packageId()).isNull();
		assertThat(room.packageId).isNull();
		verify(rooms).touch("r1");
	}

	@Test
	void anotherProvidersPackageIsNotFound() {
		var room = new SellableRoom("r1", "p1", 12_000, "USD", 4, null, NOW);
		when(rooms.findById("r1")).thenReturn(Optional.of(room));
		when(packages.findByIdAndProviderId("theirs", "p1")).thenReturn(Optional.empty());

		assertThat(issue(() -> service.update("p1", "theirs", tet("Tet")))).isEqualTo("NOT_FOUND: Package not found.");
		assertThat(issue(() -> service.cancel("p1", "theirs"))).isEqualTo("NOT_FOUND: Package not found.");
		assertThat(issue(() -> service.assign("p1", "r1", "theirs"))).isEqualTo("NOT_FOUND: Package not found.");
		assertThat(room.packageId).isNull();
		verify(rooms, never()).touch(anyString());
	}
}
