package shrinejar.roomscanner_catalogueservice.rating;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import shrinejar.roomscanner_catalogueservice.rating.dto.RatingScope;
import shrinejar.roomscanner_catalogueservice.rating.dto.RatingStatistics;
import shrinejar.roomscanner_catalogueservice.shared.web.ApiError;
import shrinejar.roomscanner_catalogueservice.shared.web.ApiPaths;
import shrinejar.roomscanner_catalogueservice.shared.web.BadParameterException;
import shrinejar.roomscanner_catalogueservice.shared.web.ErrorCode;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;

/** P2: the signed-in provider's own ratings. */
@RestController
@RequestMapping(ApiPaths.RATINGS)
class RatingController {

    private final RatingInternalApi ratingInternalApi;

    RatingController(RatingInternalApi ratingInternalApi) {
        this.ratingInternalApi = ratingInternalApi;
    }

    /** @param scope comma-separated, e.g. OVERALL,ROOM */
    @GetMapping
    ResponseEntity<?> getRatings(
        @RequestHeader(ProviderIdHeader.NAME) UUID providerId,
        @RequestParam(required = false) Set<RatingScope> scope,
        @RequestParam(required = false) String commentsCursor) {

        if (scope != null && scope.isEmpty()) {
            throw new BadParameterException("scope", "Name at least one part, or leave it out for all of them");
        }
        if (commentsCursor != null && commentsCursor.isBlank()) {
            throw new BadParameterException("commentsCursor", "Send the commentsCursor of the previous reply, or leave it out");
        }
        Optional<RatingStatistics> statistics = ratingInternalApi.statistics(providerId, scope, commentsCursor);
        if (statistics.isEmpty()) {
            return ApiError.response(ErrorCode.RATINGS_UNAVAILABLE, "Ratings are unavailable right now.");
        }
        return ResponseEntity.ok(statistics.get());
    }
}
