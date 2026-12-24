package shrinejar.roomscanner_catalogueservice.eventpicks;

import java.util.List;
import java.util.Optional;

import shrinejar.roomscanner_catalogueservice.eventpicks.dto.EventPick;

interface EventPicksApi {

    /**
     * E1: the two best rated providers with a room on sale in the city. Asks CP for ratings, which can take long, so
     * never call it inside a database transaction.
     *
     * @return empty when CP does not give the ratings now
     */
    Optional<List<EventPick>> picksFor(String cityId);
}
