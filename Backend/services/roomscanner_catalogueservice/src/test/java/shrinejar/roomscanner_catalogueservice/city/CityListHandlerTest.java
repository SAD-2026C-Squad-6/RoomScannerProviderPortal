package shrinejar.roomscanner_catalogueservice.city;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.partner.PartnerRequest;
import shrinejar.roomscanner_catalogueservice.shared.dto.CityView;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class CityListHandlerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final PartnerRequest REQUEST = new PartnerRequest("m-1", "c-1", JSON.nullNode());

    @Mock
    private CityExternalApi cityExternalApi;

    @InjectMocks
    private CityListHandler handler;

    @Test
    void answersTheOperationInTheContract() {
        assertThat(handler.operation()).isEqualTo("catalogue.cities.list");
    }

    @Test
    void repliesWithTheFieldsInTheContract() {
        when(cityExternalApi.listCities()).thenReturn(List.of(new CityView("AU-SYD", "Sydney", "AU", "Australia/Sydney")));

        JsonNode data = JSON.valueToTree(handler.handle(REQUEST));

        assertThat(data).isEqualTo(JSON.readTree("""
            {"cities": [{"cityId": "AU-SYD", "name": "Sydney", "countryCode": "AU", "timeZone": "Australia/Sydney"}]}"""));
    }

    @Test
    void aDatabaseFaultIsNotAnEmptyList() {
        when(cityExternalApi.listCities()).thenThrow(new IllegalStateException("database is down"));

        assertThatThrownBy(() -> handler.handle(REQUEST)).isInstanceOf(IllegalStateException.class);
    }
}
