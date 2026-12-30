package shrinejar.roomscanner_catalogueservice.image.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import shrinejar.roomscanner_catalogueservice.image.helper.ImageTypes;
import tools.jackson.databind.json.JsonMapper;

/** The adapter against a small stand-in for Cloudinary's API, so no account is needed. */
class CloudinaryImageStorageTest {

    private static final String SECRET = "test-secret";
    private static final ImageFiles FILES = new ImageFiles(ImageTypes.JPEG, "small".getBytes(), "large".getBytes());

    private static final String FIRST_PAGE = """
        {"resources": [
          {"public_id": "roomscanner-test/r1/old-full", "created_at": "2026-12-01T08:00:00Z"},
          {"public_id": "roomscanner-test/r1/old-thumb", "created_at": "2026-12-01T08:00:00Z"},
          {"public_id": "roomscanner-test/r1/new-full", "created_at": "2026-12-20T08:00:00Z"}],
         "next_cursor": "page2"}""";
    private static final String LAST_PAGE = """
        {"resources": [
          {"public_id": "roomscanner-test/r2/old-full", "created_at": "2026-12-01T08:00:00Z"},
          {"public_id": "roomscanner-test/added-by-hand", "created_at": "2026-12-01T08:00:00Z"},
          {"public_id": "roomscanner-test-2/r9/old-full", "created_at": "2026-12-01T08:00:00Z"}]}""";

    private record Call(String uri, String authorization, String body) {}

    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile int status = 200;
    private HttpServer cloudinary;
    private CloudinaryImageStorage storage;

    @BeforeEach
    void setUp() throws IOException {
        cloudinary = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        cloudinary.createContext("/", this::answer);
        cloudinary.start();
        storage = storage("test-key", "roomscanner-test");
    }

    @AfterEach
    void tearDown() {
        cloudinary.stop(0);
    }

    private CloudinaryImageStorage storage(String apiKey, String folder) {
        return new CloudinaryImageStorage(JsonMapper.shared(), "demo", apiKey, SECRET, folder,
            "http://localhost:" + cloudinary.getAddress().getPort(), "https://res.cloudinary.com", Duration.ofSeconds(1), Duration.ofSeconds(2));
    }

    @Test
    void uploadsBothSizesSigned() {
        storage.store("room/image", FILES);

        assertThat(calls).extracting(Call::uri).containsExactly("/v1_1/demo/image/upload", "/v1_1/demo/image/upload");
        Map<String, String> full = multipartFields(calls.get(0).body());
        assertThat(full).containsEntry("public_id", "roomscanner-test/room/image-full").containsEntry("api_key", "test-key")
            .containsEntry("asset_folder", "roomscanner-test").containsEntry("file", "large");
        assertThat(full.get("signature")).isEqualTo(CloudinaryImageStorage.sign(
            Map.of("public_id", full.get("public_id"), "overwrite", full.get("overwrite"), "asset_folder", full.get("asset_folder"),
                "timestamp", full.get("timestamp")), SECRET));
        assertThat(multipartFields(calls.get(1).body())).containsEntry("public_id", "roomscanner-test/room/image-thumb")
            .containsEntry("file", "small");
        assertThat(calls).noneMatch(call -> call.body().contains(SECRET));
    }

    // The example in Cloudinary's own documentation
    @Test
    void signsTheWayCloudinaryExpects() {
        assertThat(CloudinaryImageStorage.sign(Map.of("public_id", "sample_image", "timestamp", "1315060510",
            "eager", "w_400,h_300,c_pad|w_260,h_200,c_crop"), "abcd")).isEqualTo("bfd09f95f331f558cbd1320e67aa8d488770583e");
    }

    @Test
    void deletesBothSizes() {
        storage.delete("room/image");

        assertThat(calls).extracting(Call::uri).containsExactly("/v1_1/demo/image/destroy", "/v1_1/demo/image/destroy");
        assertThat(calls).extracting(call -> formFields(call.body()).get("public_id"))
            .containsExactly("roomscanner-test/room/image-full", "roomscanner-test/room/image-thumb");
    }

    @Test
    void linksAreHttpsAndNeedNoCall() {
        ImageLinks jpeg = storage.linksFor("room/image", ImageTypes.JPEG);

        assertThat(jpeg.thumbnailUrl()).isEqualTo("https://res.cloudinary.com/demo/image/upload/roomscanner-test/room/image-thumb.jpg");
        assertThat(jpeg.fullUrl()).isEqualTo("https://res.cloudinary.com/demo/image/upload/roomscanner-test/room/image-full.jpg");
        assertThat(storage.linksFor("room/image", ImageTypes.PNG).fullUrl()).endsWith("image-full.png");
        assertThat(calls).isEmpty();
    }

    // The last page also has a file someone added by hand and one of another folder: neither is ours to delete
    @Test
    void listsOnlyOldImagesOfItsOwnFolderAcrossPages() {
        assertThat(storage.keysStoredBefore(Instant.parse("2026-12-20T00:00:00Z"))).containsExactlyInAnyOrder("r1/old", "r2/old");

        assertThat(calls).hasSize(2).allMatch(call -> call.authorization().startsWith("Basic "));
        assertThat(calls.get(0).uri()).contains("prefix=roomscanner-test/").contains("max_results=500").doesNotContain("next_cursor");
        assertThat(calls.get(1).uri()).contains("next_cursor=page2");
    }

    @Test
    void everyFailureLooksTheSameToTheCaller() {
        status = 500;
        assertThatThrownBy(() -> storage.store("room/image", FILES)).isInstanceOf(ImageStorageException.class);
        assertThatThrownBy(() -> storage.delete("room/image")).isInstanceOf(ImageStorageException.class);
        assertThatThrownBy(() -> storage.keysStoredBefore(Instant.now())).isInstanceOf(ImageStorageException.class);

        cloudinary.stop(0);
        assertThatThrownBy(() -> storage.store("room/image", FILES)).isInstanceOf(ImageStorageException.class)
            .hasStackTraceContaining("Cloudinary").hasMessageNotContaining(SECRET);
    }

    @Test
    void aMissingSettingStopsTheStart() {
        assertThatThrownBy(() -> storage("", "roomscanner-test")).hasMessageContaining("CLOUDINARY_API_KEY");
        assertThatThrownBy(() -> storage("test-key", " ")).hasMessageContaining("CLOUDINARY_FOLDER");
    }

    // ---------- The stand-in ----------

    private void answer(HttpExchange exchange) throws IOException {
        String uri = URLDecoder.decode(exchange.getRequestURI().toString(), StandardCharsets.UTF_8);
        calls.add(new Call(uri, exchange.getRequestHeaders().getFirst("Authorization"),
            new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1)));
        String reply = !uri.contains("/resources/") ? "{\"result\": \"ok\"}" : uri.contains("next_cursor") ? LAST_PAGE : FIRST_PAGE;
        byte[] body = reply.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    private static Map<String, String> multipartFields(String body) {
        Map<String, String> fields = new TreeMap<>();
        Matcher part = Pattern.compile("name=\"([^\"]+)\".*?\r\n\r\n(.*?)\r\n--", Pattern.DOTALL).matcher(body);
        while (part.find()) {
            fields.put(part.group(1), part.group(2));
        }
        return fields;
    }

    private static Map<String, String> formFields(String body) {
        Map<String, String> fields = new TreeMap<>();
        for (String pair : body.split("&")) {
            int equals = pair.indexOf('=');
            fields.put(pair.substring(0, equals), URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8));
        }
        return fields;
    }
}
