package shrinejar.roomscanner_catalogueservice.customersearch.dto;

import java.util.List;

/** The reply to {@code catalogue.search}. "nextCursor" is null on the last page. */
public record ProviderPage(
    List<ProviderResult> providers,
    String nextCursor,
    boolean hasMore) {}
