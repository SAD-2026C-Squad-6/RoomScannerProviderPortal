package shrinejar.roomscanner_catalogueservice.image.storage;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps image files in Cloudinary; browsers load them from its CDN. The only class that knows Cloudinary.
 * Every file goes under the configured folder. The daily clean-up deletes files in that folder that this database
 * does not know, so two databases must never share a folder.
 */
@Component
@ConditionalOnProperty(name = "app.images.storage", havingValue = "cloudinary")
class CloudinaryImageStorage implements ImageStorage {

    private static final int LIST_PAGE = 500;   // the most Cloudinary returns at once

    private final RestClient api;
    private final JsonMapper jsonMapper;
    private final String apiKey;
    private final String apiSecret;
    private final String folder;
    private final String deliveryUrl;

    CloudinaryImageStorage(
        JsonMapper jsonMapper,
        @Value("${app.images.cloudinary.cloud-name}") String cloudName,
        @Value("${app.images.cloudinary.api-key}") String apiKey,
        @Value("${app.images.cloudinary.api-secret}") String apiSecret,
        @Value("${app.images.cloudinary.folder}") String folder,
        @Value("${app.images.cloudinary.api-url}") String apiUrl,
        @Value("${app.images.cloudinary.delivery-url}") String deliveryUrl,
        @Value("${app.images.cloudinary.connect-timeout}") Duration connectTimeout,
        @Value("${app.images.cloudinary.read-timeout}") Duration readTimeout) {
        // Checked at startup, so a missing setting shows at once and not at the first upload
        required("CLOUDINARY_CLOUD_NAME", cloudName);
        this.apiKey = required("CLOUDINARY_API_KEY", apiKey);
        this.apiSecret = required("CLOUDINARY_API_SECRET", apiSecret);
        this.folder = required("CLOUDINARY_FOLDER", folder);
        this.deliveryUrl = deliveryUrl + "/" + cloudName + "/image/upload/";
        this.jsonMapper = jsonMapper;

        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(connectTimeout).build());
        requests.setReadTimeout(readTimeout);
        this.api = RestClient.builder().requestFactory(requests).baseUrl(apiUrl + "/v1_1/" + cloudName).build();
    }

    private static String required(String variable, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("IMAGE_STORAGE is cloudinary, so " + variable + " must be set");
        }
        return value;
    }

    @Override
    public void store(String storageKey, ImageFiles files) {
        upload(FileNames.full(storageKey), files.full());
        upload(FileNames.thumb(storageKey), files.thumbnail());
    }

    private void upload(String name, byte[] bytes) {
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        signed(Map.of("public_id", publicId(name), "overwrite", "true")).forEach(form::add);
        form.add("file", new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return "image";   // without a file name it would be sent as an ordinary form field
            }
        });
        call("upload an image", () -> api.post().uri("/image/upload").contentType(MediaType.MULTIPART_FORM_DATA).body(form)
            .retrieve().toBodilessEntity());
    }

    // "invalidate" also clears the CDN's copies. Deleting a file that is gone answers "not found" with status 200
    @Override
    public void delete(String storageKey) {
        for (String name : new String[] { FileNames.full(storageKey), FileNames.thumb(storageKey) }) {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            signed(Map.of("public_id", publicId(name), "invalidate", "true")).forEach(form::add);
            call("delete an image", () -> api.post().uri("/image/destroy").contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
                .retrieve().toBodilessEntity());
        }
    }

    @Override
    public ImageLinks linksFor(String storageKey, String contentType) {
        String extension = FileNames.extension(contentType);
        return new ImageLinks(
            deliveryUrl + publicId(FileNames.thumb(storageKey)) + extension,
            deliveryUrl + publicId(FileNames.full(storageKey)) + extension);
    }

    @Override
    public Set<String> keysStoredBefore(Instant moment) {
        Set<String> keys = new HashSet<>();
        String cursor = null;
        do {
            JsonNode page = list(cursor);
            for (JsonNode file : page.path("resources")) {
                String publicId = file.path("public_id").asString();
                // Asked for by prefix already; checked again because the result decides what gets deleted
                if (publicId.startsWith(folder + "/") && OffsetDateTime.parse(file.path("created_at").asString()).toInstant().isBefore(moment)) {
                    FileNames.keyOf(publicId.substring(folder.length() + 1)).ifPresent(keys::add);
                }
            }
            cursor = page.hasNonNull("next_cursor") ? page.get("next_cursor").asString() : null;
        } while (cursor != null);
        return keys;
    }

    private JsonNode list(String cursor) {
        return call("list images", () -> jsonMapper.readTree(api.get()
            .uri(uri -> {
                uri.path("/resources/image/upload").queryParam("prefix", "{prefix}").queryParam("max_results", LIST_PAGE);
                return cursor == null
                    ? uri.build(folder + "/")
                    : uri.queryParam("next_cursor", "{cursor}").build(folder + "/", cursor);
            })
            .headers(headers -> headers.setBasicAuth(apiKey, apiSecret))
            .retrieve().body(String.class)));
    }

    private String publicId(String name) {
        return folder + "/" + name;
    }

    private Map<String, String> signed(Map<String, String> parameters) {
        Map<String, String> all = new TreeMap<>(parameters);
        all.put("timestamp", String.valueOf(Instant.now().getEpochSecond()));
        String signature = sign(all, apiSecret);
        all.put("api_key", apiKey);
        all.put("signature", signature);
        return all;
    }

    /** Cloudinary's signature: SHA-1 of the parameters in name order, followed by the secret. */
    static String sign(Map<String, String> parameters, String secret) {
        String text = new TreeMap<>(parameters).entrySet().stream()
            .map(parameter -> parameter.getKey() + "=" + parameter.getValue())
            .collect(Collectors.joining("&"));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest((text + secret).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Every Java runtime has SHA-1", ex);
        }
    }

    private static <T> T call(String what, Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientException | JacksonException ex) {
            throw new ImageStorageException("Cloudinary could not " + what, ex);
        }
    }
}
