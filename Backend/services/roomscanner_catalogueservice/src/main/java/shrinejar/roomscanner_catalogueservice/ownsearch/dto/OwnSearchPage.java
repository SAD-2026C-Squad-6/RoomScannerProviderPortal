package shrinejar.roomscanner_catalogueservice.ownsearch.dto;

import java.util.List;

/**
 * One page of a provider's search, in the contract's shape. Providers only see their own rooms, so "providers" holds
 * the caller, or nothing when no room fits. The page counts rooms; "nextCursor" is null on the last one.
 */
public record OwnSearchPage(
    List<OwnSearchResult> providers,
    String nextCursor) {}
