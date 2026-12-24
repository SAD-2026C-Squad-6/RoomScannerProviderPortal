package shrinejar.roomscanner_catalogueservice.customersearch.dto;

import shrinejar.roomscanner_catalogueservice.readmodel.dto.Stay;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;

/** A checked {@code catalogue.search} request. "after" is null for the first page. */
public record ProviderSearch(
    SearchQuery query,
    Stay stay,
    ProviderPosition after,
    int pageSize) {}
