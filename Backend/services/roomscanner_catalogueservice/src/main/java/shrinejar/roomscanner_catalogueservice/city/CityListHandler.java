package shrinejar.roomscanner_catalogueservice.city;

import java.util.List;

import org.springframework.stereotype.Component;

import shrinejar.roomscanner_catalogueservice.partner.PartnerRequest;
import shrinejar.roomscanner_catalogueservice.partner.PartnerRequestHandler;
import shrinejar.roomscanner_catalogueservice.shared.dto.CityView;

/** Gives the Customer Portal every city a branch can be in, for its search form and events. The request has no data. */
@Component
class CityListHandler implements PartnerRequestHandler {

    private final CityExternalApi cityExternalApi;

    CityListHandler(CityExternalApi cityExternalApi) {
        this.cityExternalApi = cityExternalApi;
    }

    @Override
    public String operation() {
        return "catalogue.cities.list";
    }

    @Override
    public CityList handle(PartnerRequest request) {
        return new CityList(cityExternalApi.listCities());
    }

    record CityList(List<CityView> cities) {}
}
