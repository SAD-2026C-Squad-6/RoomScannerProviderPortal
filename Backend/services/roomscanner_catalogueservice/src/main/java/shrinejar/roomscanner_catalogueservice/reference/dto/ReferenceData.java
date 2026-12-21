package shrinejar.roomscanner_catalogueservice.reference.dto;

import java.util.List;

import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.CityView;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;

/** The fixed choices the branch and room forms offer. */
public record ReferenceData(
    List<ProviderType> providerCategories,
    List<RoomType> roomTypes,
    List<AmenityOption> amenities,
    List<CityView> cities) {

    public record AmenityOption(Amenity code, String label) {}
}
