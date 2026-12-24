package shrinejar.roomscanner_bookingservice.sellable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import shrinejar.roomscanner_bookingservice.sellable.DiscountPackage.Audience;
import shrinejar.roomscanner_bookingservice.sellable.RoomEvents.Money;
import shrinejar.roomscanner_bookingservice.sellable.RoomEvents.RoomCreated;

class SellableServiceTest {

	static final Instant NOW = Instant.parse("2026-12-13T00:00:00Z");
	static final LocalDate DEC_20 = LocalDate.of(2026, 12, 20);

	SellableRoomRepository rooms = mock(SellableRoomRepository.class);
	DiscountPackageRepository packages = mock(DiscountPackageRepository.class);
	org.springframework.context.ApplicationEventPublisher events = org.mockito.Mockito.mock(org.springframework.context.ApplicationEventPublisher.class);
	SellableService service = new SellableService(rooms, packages, events, Clock.fixed(NOW, ZoneOffset.UTC), "UTC");

	/** Winter Saver as the design has it: 10% off check-ins from 1 Dec to 28 Feb. */
	static DiscountPackage winterSaver() {
		var p = new DiscountPackage("pk1", "p1", NOW);
		p.name = "Winter Saver";
		p.percentOff = 10;
		p.startsOn = LocalDate.of(2026, 12, 1);
		p.endsOn = LocalDate.of(2027, 2, 28);
		p.minNights = 1;
		p.audience = Audience.EVERYONE;
		return p;
	}

	RoomCreated created(String packageId) {
		return new RoomCreated("r1", "p1", "b1", null, 850_000, "VND", 4, packageId);
	}

	@Test
	void archivingClosesTheRoomAndAnnouncesItSoWaitingRequestsAreDeclined() {
		when(rooms.findById("r1")).thenReturn(Optional.empty());
		when(rooms.save(any())).thenAnswer(i -> i.getArgument(0));
		service.roomCreated(created(null));
		var room = org.mockito.ArgumentCaptor.forClass(SellableRoom.class);
		org.mockito.Mockito.verify(rooms).save(room.capture());
		when(rooms.findById("r1")).thenReturn(Optional.of(room.getValue()));

		var closed = service.archiveRequested(new RoomEvents.RoomArchiveRequested("r1", "p1", "req-1"));

		assertThat(room.getValue().closed).isTrue();
		assertThat(closed.roomId()).isEqualTo("r1");
		assertThat(closed.requestId()).isEqualTo("req-1"); // Catalogue archives only for the request it has open
		org.mockito.Mockito.verify(events).publishEvent(new SellableService.RoomOffSale("r1"));
	}

	@Test
	void aRequestSentAgainIsAnsweredAgainWithItsIdButClosesTheRoomOnlyOnce() {
		when(rooms.findById("r1")).thenReturn(Optional.empty());
		when(rooms.save(any())).thenAnswer(i -> i.getArgument(0));
		service.roomCreated(created(null));
		var room = org.mockito.ArgumentCaptor.forClass(SellableRoom.class);
		org.mockito.Mockito.verify(rooms).save(room.capture());
		when(rooms.findById("r1")).thenReturn(Optional.of(room.getValue()));

		var first = service.archiveRequested(new RoomEvents.RoomArchiveRequested("r1", "p1", "req-1"));
		var again = service.archiveRequested(new RoomEvents.RoomArchiveRequested("r1", "p1", "req-1"));

		assertThat(first.requestId()).isEqualTo("req-1");
		assertThat(again.requestId()).isEqualTo("req-1");   // the resend is answered too, in case the first answer was lost
		org.mockito.Mockito.verify(events, org.mockito.Mockito.times(1)).publishEvent(new SellableService.RoomOffSale("r1"));
		org.mockito.Mockito.verify(rooms, org.mockito.Mockito.times(1)).touch("r1");
	}

	@Test
	void acceptsTheRoomAndPricesItWithTheRunningPackage() {
		when(rooms.findById("r1")).thenReturn(Optional.empty());
		when(rooms.save(any())).thenAnswer(i -> i.getArgument(0));
		when(packages.findByIdAndProviderId("pk1", "p1")).thenReturn(Optional.of(winterSaver()));

		assertThat(service.roomCreated(created("pk1"))).isEqualTo(new RoomEvents.RoomSellable("r1", true, null));
		var room = org.mockito.ArgumentCaptor.forClass(SellableRoom.class);
		org.mockito.Mockito.verify(rooms).save(room.capture());
		assertThat(room.getValue().name).isEqualTo("Room r1"); // Catalogue sends no name yet
		assertThat(room.getValue().branchId).isEqualTo("b1");
		var reply = service.snapshot(room.getValue());

		assertThat(reply.pricePerNight()).isEqualTo(new Money(850_000, "VND"));
		assertThat(reply.baseQuantity()).isEqualTo(4);
		assertThat(reply.discount().name()).isEqualTo("Winter Saver");
		assertThat(reply.discount().type()).isEqualTo("PERCENT");
		assertThat(reply.discount().value()).isEqualTo(BigDecimal.valueOf(10));
		assertThat(reply.discount().effectiveUntil()).isEqualTo(Instant.parse("2027-03-01T00:00:00Z")); // the whole of 28 Feb
		assertThat(reply.asOf()).isEqualTo(NOW);
	}

	@Test
	void aPackageOfAnotherProviderOrACancelledOneGivesNoDiscount() {
		when(rooms.findById("r1")).thenReturn(Optional.empty());
		when(rooms.save(any())).thenAnswer(i -> i.getArgument(0));
		when(packages.findByIdAndProviderId("other", "p1")).thenReturn(Optional.empty());
		var cancelled = winterSaver();
		cancelled.cancelledAt = NOW;
		when(packages.findByIdAndProviderId("pk1", "p1")).thenReturn(Optional.of(cancelled));

		assertThat(service.snapshot(new SellableRoom("r1", "p1", 850_000, "VND", 4, "other", NOW)).discount()).isNull();
		assertThat(service.snapshot(new SellableRoom("r1", "p1", 850_000, "VND", 4, "pk1", NOW)).discount()).isNull();
	}

	@Test
	void aRepeatedMessageKeepsTheStoredPrice() {
		var stored = new SellableRoom("r1", "p1", 500_000, "VND", 1, null, NOW);
		when(rooms.findById("r1")).thenReturn(Optional.of(stored));

		assertThat(service.roomCreated(created(null)).accepted()).isTrue();
		assertThat(stored.nightlyAmount).isEqualTo(500_000);
	}

	@Test
	void aQuoteTakesThePercentageWhenTheStaySuitsThePackage() {
		var room = new SellableRoom("r1", "p1", 850_000, "VND", 4, "pk1", NOW);
		when(packages.findByIdAndProviderId("pk1", "p1")).thenReturn(Optional.of(winterSaver()));

		assertThat(service.quote(room, DEC_20, 3, 2, false))
				.isEqualTo(new Quote(new Money(850_000, "VND"), "Winter Saver", 510_000, new Money(4_590_000, "VND")));
		assertThat(service.quote(room, LocalDate.of(2027, 2, 28), 1, 1, false).discountAmount()).isEqualTo(85_000); // last day counts
		assertThat(service.quote(room, LocalDate.of(2027, 3, 1), 1, 1, false).discountName()).isNull(); // after it ends
		assertThat(service.quote(room, LocalDate.of(2026, 11, 30), 1, 1, false).discountName()).isNull(); // before it starts

		var plain = new SellableRoom("r2", "p1", 250_000, "VND", 2, null, NOW);
		assertThat(service.quote(plain, DEC_20, 2, 1, false))
				.isEqualTo(new Quote(new Money(250_000, "VND"), null, 0, new Money(500_000, "VND")));
	}

	@Test
	void aDiscountIsRoundedHalfUpToTheCent() {
		when(packages.findByIdAndProviderId("pk1", "p1")).thenReturn(Optional.of(winterSaver()));

		// 10% of 1005 cents is 100.5, of 1004 cents is 100.4
		assertThat(service.quote(new SellableRoom("r1", "p1", 1_005, "USD", 1, "pk1", NOW), DEC_20, 1, 1, false))
				.isEqualTo(new Quote(new Money(1_005, "USD"), "Winter Saver", 101, new Money(904, "USD")));
		assertThat(service.quote(new SellableRoom("r1", "p1", 1_004, "USD", 1, "pk1", NOW), DEC_20, 1, 1, false).discountAmount())
				.isEqualTo(100);
	}

	@Test
	void aQuoteChecksMinimumNightsAndPremiumMembers() {
		var room = new SellableRoom("r1", "p1", 1_000_000, "VND", 4, "pk1", NOW);
		var p = winterSaver();
		p.minNights = 3;
		p.audience = Audience.PREMIUM;
		when(packages.findByIdAndProviderId("pk1", "p1")).thenReturn(Optional.of(p));

		assertThat(service.quote(room, DEC_20, 2, 1, true).discountAmount()).isZero(); // too short
		assertThat(service.quote(room, DEC_20, 3, 1, false).discountAmount()).isZero(); // not a Premium member
		assertThat(service.quote(room, DEC_20, 3, 1, true).discountAmount()).isEqualTo(300_000);
	}
}
