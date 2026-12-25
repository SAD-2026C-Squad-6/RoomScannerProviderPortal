package shrinejar.roomscanner_catalogueservice.rating.dto;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * What CP needs to answer {@code rating.stats.get}. A null field is left out of the message: without a scope CP sends
 * every part, and without a cursor the newest comments.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RatingStatsRequest(UUID providerId, List<RatingScope> scope, String commentsCursor) {}
