package shrinejar.roomscanner_catalogueservice.customersearch;

import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderPage;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderSearch;

/** What the message handler of this module may call. */
interface ProviderSearchApi {

    /** K2: one page of the providers with a matching room that is free on every night of the stay. */
    ProviderPage search(ProviderSearch search);
}
