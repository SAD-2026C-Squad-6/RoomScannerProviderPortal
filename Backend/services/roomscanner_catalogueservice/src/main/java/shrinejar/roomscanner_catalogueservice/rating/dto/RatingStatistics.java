package shrinejar.roomscanner_catalogueservice.rating.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * CP's statistics for one provider, in the shape both contracts share. PP shows them and never recalculates or rounds
 * them (PP-RATING-M01). A part that was not asked for is null, and so is an average nobody has rated yet. The counts
 * are primitives on purpose: a reply without one is refused, not shown as 0.
 */
public record RatingStatistics(
    UUID providerId,
    Aggregate overall,
    Subcategories subcategories,
    int totalReviews,
    List<Comment> comments,
    String commentsCursor) {

    public record Aggregate(BigDecimal average, int count) {}

    public record Subcategories(Subcategory service, Subcategory friendliness, Subcategory room) {}

    public record Subcategory(BigDecimal average, int count, List<Feedback> feedback) {}

    /** How many reviews chose a preset option. starGroup says which stars offer it: STARS_1_2, STAR_3 or STARS_4_5. */
    public record Feedback(String optionCode, String label, int count, BigDecimal percent, String starGroup) {}

    public record Comment(String reviewId, int overallStars, String comment, String createdAt) {}
}
