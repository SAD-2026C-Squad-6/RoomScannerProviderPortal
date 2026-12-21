package shrinejar.roomscanner_catalogueservice.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi;
import shrinejar.roomscanner_catalogueservice.idempotency.IdempotencyExternalApi.CreateRequest;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResult;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageResultStatus;
import shrinejar.roomscanner_catalogueservice.image.dto.RoomImages;
import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;
import shrinejar.roomscanner_catalogueservice.shared.web.IdempotencyKeyHeader;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;

/** Real HTTP handling around a mock service; no database. */
@WebMvcTest(ImageController.class)
class ImageControllerTest {

    private static final UUID PROVIDER = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ImageInternalApi imageInternalApi;

    @MockitoBean
    private IdempotencyExternalApi idempotencyExternalApi;

    @Test
    void uploadGoesThroughTheIdempotencyCheckWithItsKey() throws Exception {
        UUID roomId = UUID.randomUUID();
        UUID imageId = UUID.randomUUID();
        byte[] bytes = { 1, 2, 3 };
        when(imageInternalApi.upload(PROVIDER, roomId, bytes)).thenReturn(ImageResult.success(new RoomImages(roomId,
            List.of(new ImageSummary(imageId, "/thumb", "/full", "image/png", 0)), 4)));
        when(idempotencyExternalApi.once(any(), any(), any(), any())).thenAnswer(call -> call.<Supplier<?>>getArgument(3).get());

        mockMvc.perform(multipart("/api/v1/catalogue/rooms/{roomId}/images", roomId).file("file", bytes)
                .header(ProviderIdHeader.NAME, PROVIDER).header(IdempotencyKeyHeader.NAME, "key-1"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.roomId").value(roomId.toString()))
            .andExpect(jsonPath("$.images[0].imageId").value(imageId.toString()))
            .andExpect(jsonPath("$.version").value(4));

        ArgumentCaptor<CreateRequest> request = ArgumentCaptor.forClass(CreateRequest.class);
        verify(idempotencyExternalApi).once(request.capture(), any(), any(), any());
        assertThat(request.getValue().providerId()).isEqualTo(PROVIDER);
        assertThat(request.getValue().key()).isEqualTo("key-1");
        assertThat(request.getValue().operation()).isEqualTo("POST /api/v1/catalogue/rooms/" + roomId + "/images");
        assertThat(request.getValue().body()).isEqualTo(bytes);
    }

    @Test
    void anUnavailableStorageAnswers503() throws Exception {
        when(idempotencyExternalApi.once(any(), any(), any(), any()))
            .thenReturn(ImageResult.failed(ImageResultStatus.STORAGE_UNAVAILABLE, "file", "The image storage is not available"));

        mockMvc.perform(multipart("/api/v1/catalogue/rooms/{roomId}/images", UUID.randomUUID()).file("file", new byte[] { 1 })
                .header(ProviderIdHeader.NAME, PROVIDER))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
            .andExpect(jsonPath("$.details[0].field").value("file"));
    }
}
