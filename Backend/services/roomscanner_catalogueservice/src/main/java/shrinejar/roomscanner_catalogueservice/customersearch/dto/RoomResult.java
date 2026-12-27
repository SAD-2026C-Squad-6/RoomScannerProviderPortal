package shrinejar.roomscanner_catalogueservice.customersearch.dto;

import java.util.List;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.readmodel.dto.DiscountSnapshot;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Money;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;

/**
 * A room a customer can pick on CP's provider page. The quantity, price and discount are null when Booking and
 * payment's read model cannot tell them: CP shows "check availability" then.
 *
 * @param images web addresses in display order, the cover first
 * @param premiumDiscount for display only: what a premium customer pays is worked out in Booking and payment's quote
 */
public record RoomResult(
    UUID roomId,
    UUID branchId,
    String branchName,
    String branchAddress,
    String cityId,
    String cityName,
    String name,
    RoomType roomType,
    int capacity,
    List<Amenity> amenities,
    List<String> images,
    Integer quantityAvailable,
    Money pricePerNight,
    DiscountSnapshot premiumDiscount) {}
