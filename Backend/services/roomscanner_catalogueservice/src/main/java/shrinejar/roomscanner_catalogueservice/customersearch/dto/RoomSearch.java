package shrinejar.roomscanner_catalogueservice.customersearch.dto;

import shrinejar.roomscanner_catalogueservice.readmodel.dto.Stay;
import shrinejar.roomscanner_catalogueservice.search.dto.SearchQuery;

/** A checked {@code catalogue.provider.get} request. The query always names the provider. */
public record RoomSearch(
    SearchQuery query,
    Stay stay) {}
