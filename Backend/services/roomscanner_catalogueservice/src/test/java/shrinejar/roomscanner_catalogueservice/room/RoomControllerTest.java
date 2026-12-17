package shrinejar.roomscanner_catalogueservice.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RoomInternalApi roomInternalApi;

    @MockitoBean
    private IdempotencyExternalApi idempotencyExternalApi;

    @ParameterizedTest
    @CsvSource({ "nightlyPrice, 50.75", "capacity, 2.9", "startingQuantity, 1.5", "nightlyPrice, true" })
    void aWholeNumberFieldRefusesOtherValuesAndIsNamedInTheReply(String field, String value) throws Exception {
        mockMvc.perform(post("/rooms").header(ProviderIdHeader.NAME, PROVIDER)
                .contentType(MediaType.APPLICATION_JSON).content("{\"" + field + "\": " + value + "}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.errors." + field + ".code").value("INVALID"));
        verifyNoInteractions(roomInternalApi);
    }

    @Test
    void theIdempotencyKeyIsPassedOnAndItsErrorsAreReported() throws Exception {
        when(idempotencyExternalApi.once(any(), any(), any(), any())).thenThrow(IdempotencyKeyException.reused());

        mockMvc.perform(post("/rooms").header(ProviderIdHeader.NAME, PROVIDER).header(IdempotencyKeyHeader.NAME, "key-1")
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("STATE_CONFLICT"))
            .andExpect(jsonPath("$.errors['Idempotency-Key'].code").value("REUSED"));

        ArgumentCaptor<CreateRequest> request = ArgumentCaptor.forClass(CreateRequest.class);
        verify(idempotencyExternalApi).once(request.capture(), any(), any(), any());
        assertThat(request.getValue().key()).isEqualTo("key-1");
        assertThat(request.getValue().providerId()).hasToString(PROVIDER);
        assertThat(request.getValue().operation()).isEqualTo("POST /rooms");
    }

    @Test
    void brokenJsonIsRefusedWithoutNamingAField() throws Exception {
        mockMvc.perform(post("/rooms").header(ProviderIdHeader.NAME, PROVIDER)
                .contentType(MediaType.APPLICATION_JSON).content("{ broken"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    void springsOwnErrorsCarryACodeToo() throws Exception {
        mockMvc.perform(get("/no-such-path"))
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(put("/rooms"))
            .andExpect(status().isMethodNotAllowed()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mockMvc.perform(post("/rooms").header(ProviderIdHeader.NAME, PROVIDER).contentType(MediaType.TEXT_PLAIN).content("x"))
            .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void ownErrorCodesAreKept() throws Exception {
        when(roomInternalApi.getRoom(any(), any())).thenReturn(RoomResult.notFound());

        mockMvc.perform(get("/rooms/{id}", UUID.randomUUID()).header(ProviderIdHeader.NAME, PROVIDER))
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(get("/rooms/{id}", UUID.randomUUID()))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }
}
