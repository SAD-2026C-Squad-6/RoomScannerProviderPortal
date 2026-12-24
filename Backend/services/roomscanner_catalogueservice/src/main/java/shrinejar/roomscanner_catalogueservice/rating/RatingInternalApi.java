package shrinejar.roomscanner_catalogueservice.rating;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.rating.dto.RatingScope;
import shrinejar.roomscanner_catalogueservice.rating.dto.RatingStatistics;

/** What the controller of this module may call. */
interface RatingInternalApi {

    /**
     * Asks CP for the provider's statistics; nothing is kept, so every call asks again. Can take up to 18 seconds.
     *
     * @param scope the parts to ask for; null for all of them
     * @param commentsCursor where the next comments start; null for the newest
     * @return empty when CP cannot give them right now
     */
    Optional<RatingStatistics> statistics(UUID providerId, Set<RatingScope> scope, String commentsCursor);
}
