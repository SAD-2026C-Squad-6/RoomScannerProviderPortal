package shrinejar.roomscanner_bookingservice.sellable;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.AssignRequest;
import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.PackageInput;
import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.PackageList;
import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.PackageView;
import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.RoomList;
import shrinejar.roomscanner_bookingservice.sellable.DiscountApi.RoomView;
import shrinejar.roomscanner_bookingservice.shared.ApiException;

/** The provider's discount packages. X-Provider-Id is set by the gateway from the session, never by the browser. */
@RestController
@RequestMapping("/api/v1/discounts")
class DiscountController {

	private final DiscountService service;

	DiscountController(DiscountService service) {
		this.service = service;
	}

	@GetMapping("/packages")
	PackageList packages(@RequestHeader("X-Provider-Id") String providerId) {
		return service.list(providerId);
	}

	@PostMapping("/packages")
	@ResponseStatus(HttpStatus.CREATED)
	PackageView create(@RequestHeader("X-Provider-Id") String providerId, @RequestBody PackageInput body) {
		return service.create(providerId, body);
	}

	@PutMapping("/packages/{packageId}")
	PackageView update(@RequestHeader("X-Provider-Id") String providerId, @PathVariable String packageId,
			@RequestBody PackageInput body) {
		return service.update(providerId, packageId, body);
	}

	@PostMapping("/packages/{packageId}/cancel")
	PackageView cancel(@RequestHeader("X-Provider-Id") String providerId, @PathVariable String packageId) {
		return service.cancel(providerId, packageId);
	}

	@GetMapping("/rooms")
	RoomList rooms(@RequestHeader("X-Provider-Id") String providerId) {
		return service.rooms(providerId);
	}

	@PutMapping("/rooms/{roomId}")
	RoomView assign(@RequestHeader("X-Provider-Id") String providerId, @PathVariable String roomId,
			@RequestBody AssignRequest body) {
		if (body == null) throw ApiException.invalid("packageId", "Pick a package, or none.");
		return service.assign(providerId, roomId, body.packageId());
	}
}
