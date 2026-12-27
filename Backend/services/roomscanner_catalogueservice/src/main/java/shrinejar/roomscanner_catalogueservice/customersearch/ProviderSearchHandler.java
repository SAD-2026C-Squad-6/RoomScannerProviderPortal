package shrinejar.roomscanner_catalogueservice.customersearch;

import org.springframework.stereotype.Component;

import shrinejar.roomscanner_catalogueservice.customersearch.dto.ProviderPage;
import shrinejar.roomscanner_catalogueservice.partner.PartnerRequest;
import shrinejar.roomscanner_catalogueservice.partner.PartnerRequestHandler;

/** K2: the Customer Portal's search page (PP-SEARCH-S01, S02, M01, M02, U02). */
@Component
class ProviderSearchHandler implements PartnerRequestHandler {

    private final SearchRequestReader searchRequestReader;
    private final ProviderSearchApi providerSearchApi;

    ProviderSearchHandler(SearchRequestReader searchRequestReader, ProviderSearchApi providerSearchApi) {
        this.searchRequestReader = searchRequestReader;
        this.providerSearchApi = providerSearchApi;
    }

    @Override
    public String operation() {
        return "catalogue.search";
    }

    @Override
    public ProviderPage handle(PartnerRequest request) {
        return providerSearchApi.search(searchRequestReader.providerSearch(request.data()));
    }
}
