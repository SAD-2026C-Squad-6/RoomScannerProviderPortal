package shrinejar.roomscanner_catalogueservice.ownsearch;

import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.ownsearch.dto.OwnSearchForm;
import shrinejar.roomscanner_catalogueservice.ownsearch.dto.OwnSearchPage;

/** What the controller of this module may call. */
interface OwnSearchApi {

    /** P1: the provider's own rooms that fit the search, with its ratings. Takes up to 18 seconds while CP is silent. */
    OwnSearchPage search(UUID providerId, OwnSearchForm form);
}
