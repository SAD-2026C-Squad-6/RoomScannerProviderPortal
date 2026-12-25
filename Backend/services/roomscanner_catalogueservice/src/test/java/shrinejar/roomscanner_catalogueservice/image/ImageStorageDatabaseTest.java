package shrinejar.roomscanner_catalogueservice.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import shrinejar.roomscanner_catalogueservice.image.dto.ImageResultStatus;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageStorage;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageStorageException;
import shrinejar.roomscanner_catalogueservice.shared.web.ApiPaths;
import shrinejar.roomscanner_catalogueservice.shared.web.ProviderIdHeader;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Files and rows together, on a real PostgreSQL: which goes first, and what is left when the storage fails (R12). */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = { "app.outbox.relay-enabled=false", "spring.kafka.listener.auto-startup=false" })
@AutoConfigureMockMvc
class ImageStorageDatabaseTest {

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @TempDir
    private static Path images;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private JdbcClient db;

    @Autowired
    private ImageInternalApi imageInternalApi;

    @Autowired
    private OrphanImageJob orphanImageJob;

    @Autowired
    private PlatformTransactionManager transactions;

    @MockitoSpyBean
    private ImageStorage imageStorage;

    private final UUID provider = UUID.randomUUID();
    private final UUID room = UUID.randomUUID();

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add("app.db.url", POSTGRES::getJdbcUrl);
        registry.add("app.db.username", POSTGRES::getUsername);
        registry.add("app.db.password", POSTGRES::getPassword);
        registry.add("app.images.local.directory", images::toString);
    }

    @BeforeEach
    void anActiveRoom() {
        UUID branch = UUID.randomUUID();
        db.sql("INSERT INTO branch (branch_id, provider_id, city_id, name, address) VALUES (?, ?, 'VN-HCM', 'B', '1 Le Loi')")
            .param(branch).param(provider).update();
        db.sql("INSERT INTO room_identity (room_id, branch_id, provider_id) VALUES (?, ?, ?)")
            .param(room).param(branch).param(provider).update();
        db.sql("INSERT INTO room_listing (room_id, name, room_type, capacity, status) VALUES (?, 'R', 'DOUBLE', 2, 'ACTIVE')")
            .param(room).update();
    }

    @Test
    void theDatabaseKeepsOnlyTheKeyAndTheFilesAreSavedBeforeTheRow() throws Exception {
        AtomicInteger rowsDuringUpload = new AtomicInteger(-1);
        doAnswer(call -> {
            rowsDuringUpload.set(rows());
            return call.callRealMethod();
        }).when(imageStorage).store(anyString(), any());

        JsonNode image = upload(TestImages.jpeg(2000, 1000));

        assertThat(rowsDuringUpload).hasValue(0);
        assertThat(db.sql("SELECT storage_key FROM room_image WHERE room_id = ?").param(room).query(String.class).single())
            .isEqualTo(keyOf(image));
        assertThat(db.sql("SELECT column_name FROM information_schema.columns WHERE table_name = 'room_image'").query(String.class).list())
            .containsExactlyInAnyOrder("image_id", "room_id", "storage_key", "content_type", "position");
        assertThat(TestImages.read(load(image, "fullUrl")).getWidth()).isEqualTo(1600);
        assertThat(TestImages.read(load(image, "thumbnailUrl")).getWidth()).isEqualTo(400);
    }

    @Test
    void whenTheStorageIsDownAnUploadAnswers503AndTheOtherImagesStay() throws Exception {
        JsonNode first = upload(TestImages.png(50, 50));
        JsonNode before = read(200, get(roomUrl("")));
        doThrow(new ImageStorageException("down", null)).when(imageStorage).store(anyString(), any());

        JsonNode failed = read(503, multipart(roomUrl("/images")).file("file", TestImages.png(60, 60)));

        assertThat(failed.get("code").asString()).isEqualTo("SERVICE_UNAVAILABLE");
        assertThat(read(200, get(roomUrl("")))).isEqualTo(before);   // same images, same version
        assertThat(load(first, "fullUrl")).isNotEmpty();
    }

    @Test
    void filesGoOnlyAfterTheDeleteIsCommitted() throws Exception {
        JsonNode image = upload(TestImages.png(50, 50));
        UUID imageId = UUID.fromString(image.get("imageId").asString());

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            assertThat(imageInternalApi.delete(provider, room, imageId).status()).isEqualTo(ImageResultStatus.SUCCESS);
            status.setRollbackOnly();   // as if the commit failed
        });
        assertThat(rows()).isEqualTo(1);
        verify(imageStorage, never()).delete(anyString());
        assertThat(load(image, "fullUrl")).isNotEmpty();

        read(200, delete(roomUrl("/images/" + imageId)));
        assertThat(rows()).isZero();
        verify(imageStorage).delete(keyOf(image));
        assertThat(call(get(image.get("fullUrl").asString())).getStatus()).isEqualTo(404);
    }

    // The storage calls both files old, so only the rows decide which one goes
    @Test
    void theDailyCleanUpKeepsEveryImageThatHasARow() throws Exception {
        JsonNode image = upload(TestImages.png(50, 50));
        String orphan = room + "/" + UUID.randomUUID();
        doReturn(Set.of(keyOf(image), orphan)).when(imageStorage).keysStoredBefore(any());

        orphanImageJob.deleteOrphanFiles();

        verify(imageStorage).delete(orphan);
        verify(imageStorage, never()).delete(keyOf(image));
        assertThat(load(image, "fullUrl")).isNotEmpty();
    }

    @Test
    void aLocalFileAddressTakesOnlyIds() throws Exception {
        assertThat(call(get(ApiPaths.CATALOGUE + "/images/{room}/{file}/full", room, "pom.xml")).getStatus()).isEqualTo(400);
        assertThat(call(get(ApiPaths.CATALOGUE + "/images/{room}/{file}/full", room, UUID.randomUUID())).getStatus()).isEqualTo(404);
    }

    // ---------- Helpers ----------

    private String roomUrl(String path) {
        return ApiPaths.CATALOGUE + "/rooms/" + room + path;
    }

    private JsonNode upload(byte[] file) throws Exception {
        return read(201, multipart(roomUrl("/images")).file("file", file)).get("images").get(0);
    }

    private String keyOf(JsonNode image) {
        return room + "/" + image.get("imageId").asString();
    }

    private int rows() {
        return db.sql("SELECT count(*) FROM room_image WHERE room_id = ?").param(room).query(Integer.class).single();
    }

    // As a browser does: no provider header
    private byte[] load(JsonNode image, String size) throws Exception {
        MockHttpServletResponse response = mockMvc.perform(get(image.get(size).asString())).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo(image.get("contentType").asString());
        return response.getContentAsByteArray();
    }

    private MockHttpServletResponse call(AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        return mockMvc.perform(request.header(ProviderIdHeader.NAME, provider)).andReturn().getResponse();
    }

    private JsonNode read(int expectedStatus, AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        MockHttpServletResponse response = call(request);
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(expectedStatus);
        return jsonMapper.readTree(response.getContentAsString());
    }
}
