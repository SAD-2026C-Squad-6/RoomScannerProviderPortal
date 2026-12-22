package shrinejar.roomscanner_catalogueservice.branch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import shrinejar.roomscanner_catalogueservice.branch.dto.BranchForm;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchResult;
import shrinejar.roomscanner_catalogueservice.branch.dto.BranchView;
import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi;
import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi.CreateRequest;
import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;
import shrinejar.roomscanner_catalogueservice.shared.web.IdempotencyKeyHeader;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;

/** Real HTTP handling around a mock service; no database. */
@WebMvcTest(BranchController.class)
class BranchControllerTest {

    private static final UUID PROVIDER = UUID.randomUUID();
    private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2026-12-11T03:15:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BranchInternalApi branchInternalApi;

    @MockitoBean
    private IdempotencyExternalApi idempotencyExternalApi;

    @Test
    void createGoesThroughTheIdempotencyCheckWithItsKey() throws Exception {
        UUID branchId = UUID.randomUUID();
        BranchForm form = new BranchForm("Saigon Central", "1 Le Loi", "VN-HCM", null);
        when(branchInternalApi.createBranch(PROVIDER, form)).thenReturn(BranchResult.success(
            new BranchView(branchId, "Saigon Central", "1 Le Loi", "VN-HCM", "Ho Chi Minh City", "VN",
                "Asia/Ho_Chi_Minh", ProviderType.HOTEL, 1, CREATED_AT, CREATED_AT, 0)));
        when(idempotencyExternalApi.once(any(), any(), any(), any())).thenAnswer(call -> call.<Supplier<?>>getArgument(3).get());

        mockMvc.perform(post(BranchController.PATH).header(ProviderIdHeader.NAME, PROVIDER).header(IdempotencyKeyHeader.NAME, "key-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"Saigon Central\", \"address\": \"1 Le Loi\", \"cityId\": \"VN-HCM\"}"))
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", "/api/v1/catalogue/branches/" + branchId))
            .andExpect(jsonPath("$.branchId").value(branchId.toString()))
            .andExpect(jsonPath("$.providerCategory").value("Hotel"))
            .andExpect(jsonPath("$.createdAt").value("2026-12-11T03:15:00Z"));

        ArgumentCaptor<CreateRequest> request = ArgumentCaptor.forClass(CreateRequest.class);
        verify(idempotencyExternalApi).once(request.capture(), any(), any(), any());
        assertThat(request.getValue()).isEqualTo(new CreateRequest(PROVIDER, "key-1", "POST /api/v1/catalogue/branches", form));
    }
}
