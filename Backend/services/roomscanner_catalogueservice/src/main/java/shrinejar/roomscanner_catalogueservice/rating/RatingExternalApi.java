package shrinejar.roomscanner_catalogueservice.rating;

import java.util.Optional;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.rating.dto.RatingStatistics;

/** Ratings for other modules: a provider's own search and event recommendations. */
public interface RatingExternalApi {

    /**
     * The provider's Overall rating and newest comments, fresh from CP. Can take up to 18 seconds, so never call it
     * inside a database transaction.
     *
     * @return empty when CP cannot give them right now
     */
    Optional<RatingStatistics> overall(UUID providerId);
}
