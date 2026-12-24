package shrinejar.roomscanner_catalogueservice.ownsearch.dto;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

import shrinejar.roomscanner_catalogueservice.rating.dto.RatingStatistics;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Money;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;

/**
 * The caller and the rooms of this page (PP-SEARCH-S02). The contract has all of it except the room's name, branch
 * and amenities, and the comments: the requirement asks for those, so they are added here.
 */
public record OwnSearchResult(
    UUID providerId,
    String name,
    String logoUrl,
    ProviderType type,
    List<Amenity> amenities,
    List<RoomType> roomTypes,
    List<RoomSummary> roomSummaries,
    Rating rating) {

    /**
     * @param quantityAvailable free rooms on every night of the stay, or every room of this kind without dates; null
     *        with "CHECK_AVAILABILITY" when Booking and payment's read model cannot tell
     */
    public record RoomSummary(
        UUID roomId,
        String name,
        RoomType roomType,
        UUID branchId,
        String branchName,
        List<Amenity> amenities,
        Integer quantityAvailable,
        Money pricePerNight,
        @JsonInclude(JsonInclude.Include.NON_NULL) String availabilityStatus) {

        public static final String CHECK_AVAILABILITY = "CHECK_AVAILABILITY";
    }

    /** Either CP's numbers, exactly as sent, or only the status "UNAVAILABLE". Nobody rated yet: a count of 0. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Rating(
        RatingStatistics.Aggregate overall,
        List<RatingStatistics.Comment> comments,
        String status) {

        public static final Rating UNAVAILABLE = new Rating(null, null, "UNAVAILABLE");

        public static Rating of(RatingStatistics statistics) {
            return new Rating(statistics.overall(), statistics.comments() == null ? List.of() : statistics.comments(), null);
        }
    }
}
