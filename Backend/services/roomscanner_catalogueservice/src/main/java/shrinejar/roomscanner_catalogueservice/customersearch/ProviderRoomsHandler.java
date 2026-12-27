package shrinejar.roomscanner_catalogueservice.customersearch;

import org.springframework.stereotype.Component;

import shrinejar.roomscanner_catalogueservice.customersearch.dto.RoomPage;
import shrinejar.roomscanner_catalogueservice.partner.PartnerError;
import shrinejar.roomscanner_catalogueservice.partner.PartnerException;
import shrinejar.roomscanner_catalogueservice.partner.PartnerRequest;
import shrinejar.roomscanner_catalogueservice.partner.PartnerRequestHandler;

/** K3: a provider's page in the Customer Portal (PP-SEARCH-S03, PP-ROOM-U02). */
@Component
class ProviderRoomsHandler implements PartnerRequestHandler {

    private final SearchRequestReader searchRequestReader;
    private final ProviderRoomsApi providerRoomsApi;

    ProviderRoomsHandler(SearchRequestReader searchRequestReader, ProviderRoomsApi providerRoomsApi) {
        this.searchRequestReader = searchRequestReader;
        this.providerRoomsApi = providerRoomsApi;
    }

    @Override
    public String operation() {
        return "catalogue.provider.get";
    }

    @Override
    public RoomPage handle(PartnerRequest request) {
        return providerRoomsApi.rooms(searchRequestReader.roomSearch(request.data()))
            .orElseThrow(() -> new PartnerException(PartnerError.NOT_FOUND, "There is no such provider with rooms on sale"));
    }
}
