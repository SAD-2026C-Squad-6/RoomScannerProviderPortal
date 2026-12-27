package shrinejar.roomscanner_catalogueservice.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi;
import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi.CreateRequest;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.shared.web.IdempotencyKeyException;
import shrinejar.roomscanner_catalogueservice.shared.web.IdempotencyKeyHeader;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;

/** Real HTTP handling (JSON settings, error replies) around a mock service; no database. */
@WebMvcTest(RoomController.class)
class RoomControllerTest {

    private static final String PROVIDER = UUID.randomUUID().toString();
    private static final UUID BRANCH = UUID.randomUUID();
    private static final String ROOMS = "/api/v1/catalogue/branches/" + BRANCH + "/rooms";
    private static final String ROOM = "/api/v1/catalogue/rooms/{id}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RoomInternalApi roomInternalApi;

    @MockitoBean
    private IdempotencyExternalApi idempotencyExternalApi;

    @ParameterizedTest
    @CsvSource({ "capacity, 2.9", "sellable.baseQuantity, 1.5", "sellable.nightlyRate.amount, 50.75", "sellable.nightlyRate.amount, true" })
    void aWholeNumberFieldRefusesOtherValuesAndIsNamedInTheReply(String field, String value) throws Exception {
        String body = "{\"" + field.replace(".", "\": {\"") + "\": " + value + "}".repeat(field.split("\\.").length);
        mockMvc.perform(post(ROOMS).header(ProviderIdHeader.NAME, PROVIDER).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
            .andExpect(jsonPath("$.details[0].field").value(field));
        verifyNoInteractions(roomInternalApi);
    }

    @Test
    void anEditRefusesFieldsItDoesNotTake() throws Exception {
        mockMvc.perform(patch(ROOM, UUID.randomUUID()).header(ProviderIdHeader.NAME, PROVIDER)
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\": 1, \"sellable\": {}}"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
            .andExpect(jsonPath("$.details[0].field").value("sellable"));
        verifyNoInteractions(roomInternalApi);
    }

    @ParameterizedTest
    @CsvSource({ "limit, 0", "limit, 51", "limit, x", "cursor, not-a-cursor", "status, ARCHIVED", "branchId, 1" })
    void aListNamesTheQueryParameterItCannotUse(String parameter, String value) throws Exception {
        mockMvc.perform(get("/api/v1/catalogue/rooms").param(parameter, value).header(ProviderIdHeader.NAME, PROVIDER))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
            .andExpect(jsonPath("$.details[0].field").value(parameter));
    }

    @Test
    void theIdempotencyKeyIsPassedOnAndItsErrorsAreReported() throws Exception {
        when(idempotencyExternalApi.once(any(), any(), any(), any())).thenThrow(IdempotencyKeyException.reused());

        mockMvc.perform(post(ROOMS).header(ProviderIdHeader.NAME, PROVIDER).header(IdempotencyKeyHeader.NAME, "key-1")
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"))
            .andExpect(jsonPath("$.details[0].field").value("Idempotency-Key"));

        ArgumentCaptor<CreateRequest> request = ArgumentCaptor.forClass(CreateRequest.class);
        verify(idempotencyExternalApi).once(request.capture(), any(), any(), any());
        assertThat(request.getValue().key()).isEqualTo("key-1");
        assertThat(request.getValue().providerId()).hasToString(PROVIDER);
        assertThat(request.getValue().operation()).isEqualTo("POST " + ROOMS);
    }

    @Test
    void brokenJsonIsRefusedWithoutNamingAField() throws Exception {
        mockMvc.perform(post(ROOMS).header(ProviderIdHeader.NAME, PROVIDER)
                .contentType(MediaType.APPLICATION_JSON).content("{ broken"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
            .andExpect(jsonPath("$.details").isEmpty());
    }

    @Test
    void springsOwnErrorsCarryACodeToo() throws Exception {
        mockMvc.perform(get("/no-such-path"))
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(put(ROOMS))
            .andExpect(status().isMethodNotAllowed()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mockMvc.perform(post(ROOMS).header(ProviderIdHeader.NAME, PROVIDER).contentType(MediaType.TEXT_PLAIN).content("x"))
            .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void ownErrorCodesAreKept() throws Exception {
        when(roomInternalApi.getRoomDetail(any(), any())).thenReturn(Optional.empty());

        mockMvc.perform(get(ROOM, UUID.randomUUID()).header(ProviderIdHeader.NAME, PROVIDER))
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(get(ROOM, UUID.randomUUID()))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
