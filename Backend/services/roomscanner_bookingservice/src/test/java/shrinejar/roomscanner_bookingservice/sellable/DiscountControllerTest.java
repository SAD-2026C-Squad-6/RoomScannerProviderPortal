package shrinejar.roomscanner_bookingservice.sellable;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.PackageInput;
import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.PackageList;
import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.PackageStatus;
import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.PackageView;
import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.RoomView;
import shrinejar.roomscanner_bookingservice.sellable.RoomEvents.Money;
import shrinejar.roomscanner_bookingservice.shared.ApiErrorHandler;

/** The discounts endpoints: paths, JSON and the provider header. */
class DiscountControllerTest {

	static final PackageView TET = new PackageView("pk1", "Tet Holiday", 12, PackageStatus.ACTIVE, 0, null);

	DiscountService service = mock(DiscountService.class);
	MockMvc mvc = MockMvcBuilders.standaloneSetup(new DiscountController(service)).setControllerAdvice(new ApiErrorHandler()).build();

	@Test
	void createsAPackageFromItsJson() throws Exception {
		when(service.create("p1", new PackageInput("Tet Holiday", 12))).thenReturn(TET);

		mvc.perform(post("/api/v1/discounts/packages").header("X-Provider-Id", "p1").contentType(MediaType.APPLICATION_JSON).content("""
				{ "name": "Tet Holiday", "percentOff": 12 }"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.packageId").value("pk1"))
				.andExpect(jsonPath("$.percentOff").value(12))
				.andExpect(jsonPath("$.status").value("ACTIVE"));
	}

	@Test
	void assignsAPackageOrNone() throws Exception {
		when(service.assign(any(), any(), any())).thenReturn(new RoomView("r1", "Deluxe", "b1", new Money(12_000, "USD"), null));

		mvc.perform(put("/api/v1/discounts/rooms/r1").header("X-Provider-Id", "p1").contentType(MediaType.APPLICATION_JSON)
				.content("{ \"packageId\": \"pk1\" }")).andExpect(status().isOk());
		mvc.perform(put("/api/v1/discounts/rooms/r1").header("X-Provider-Id", "p1").contentType(MediaType.APPLICATION_JSON)
				.content("{ \"packageId\": null }")).andExpect(status().isOk()).andExpect(jsonPath("$.nightlyRate.amount").value(12000));

		verify(service).assign("p1", "r1", "pk1");
		verify(service).assign("p1", "r1", null);
	}

	@Test
	void listsAndCancels() throws Exception {
		when(service.list("p1")).thenReturn(new PackageList(List.of(TET)));
		when(service.cancel("p1", "pk1")).thenReturn(TET);

		mvc.perform(get("/api/v1/discounts/packages").header("X-Provider-Id", "p1"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.items[0].name").value("Tet Holiday"));
		mvc.perform(post("/api/v1/discounts/packages/pk1/cancel").header("X-Provider-Id", "p1")).andExpect(status().isOk());
		verify(service).cancel("p1", "pk1");
	}

	@Test
	void refusesACallWithoutAProviderOrWithBrokenJson() throws Exception {
		mvc.perform(get("/api/v1/discounts/rooms")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mvc.perform(post("/api/v1/discounts/packages").header("X-Provider-Id", "p1").contentType(MediaType.APPLICATION_JSON)
				.content("{ \"percentOff\": \"lots\" }")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		verifyNoInteractions(service);
	}
}
