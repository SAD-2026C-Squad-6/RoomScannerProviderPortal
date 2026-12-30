package shrinejar.roomscanner_accountservice.account.lib;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import shrinejar.roomscanner_accountservice.account.config.CloudinaryProperties;
import shrinejar.roomscanner_accountservice.shared.FieldErrorsException;
import shrinejar.roomscanner_accountservice.shared.dto.FieldError;
import shrinejar.roomscanner_accountservice.shared.helper.FieldFormatToolset;

/** Stores the provider logos in Cloudinary, which also resizes and compresses them. */
@Component
@EnableConfigurationProperties(CloudinaryProperties.class)
public class CloudinaryClient {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryClient.class);

    private static final String API_URL = "https://api.cloudinary.com/v1_1/{cloudName}/image/{action}";
    private static final String IMAGE_URL = "https://res.cloudinary.com/%s/image/upload/%s.%s";
    private static final String FOLDER = "provider-logos/";
    // Applied before the image is stored: fits in 256x256, keeps its shape and is never enlarged
    private static final String RESIZE = "c_limit,h_256,q_80,w_256";
    private static final String FORMAT = "webp";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    // Shorter than the API Gateway's 20 s, so the provider gets our answer and not the gateway's
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(12);

    private final CloudinaryProperties cloudinaryProperties;
    private final RestClient restClient;

    @Autowired
    CloudinaryClient(CloudinaryProperties cloudinaryProperties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(READ_TIMEOUT);

        this.cloudinaryProperties = cloudinaryProperties;
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    // Constructor for automated testing
    CloudinaryClient(CloudinaryProperties cloudinaryProperties, RestClient.Builder builder) {
        this.cloudinaryProperties = cloudinaryProperties;
        this.restClient = builder.build();
    }

    // Returns the key to store on the account. Every upload gets a new one, so browsers never show an old logo
    public String uploadLogo(byte[] image) {
        if (FieldFormatToolset.isBlank(cloudinaryProperties.cloudName())
            || FieldFormatToolset.isBlank(cloudinaryProperties.apiKey())
            || FieldFormatToolset.isBlank(cloudinaryProperties.apiSecret())) {
            log.error("Logos cannot be uploaded: set CLOUDINARY_CLOUD_NAME, CLOUDINARY_API_KEY and CLOUDINARY_API_SECRET");
            throw unavailable();
        }

        String storageKey = FOLDER + UUID.randomUUID();
        MultiValueMap<String, Object> form = buildSignedForm(Map.of(
            "public_id", storageKey,
            "asset_folder", "provider-logos",   // the folder shown in the Cloudinary console
            "transformation", RESIZE,
            "format", FORMAT));
        form.add("file", new ByteArrayResource(image) {
            // Without a file name it would be sent as text
            @Override
            public String getFilename() {
                return "logo";
            }
        });

        try {
            send("upload", form);
        } catch (HttpClientErrorException e) {
            // It starts like an image, but Cloudinary cannot read the rest
            if (e.getResponseBodyAsString().contains("Invalid image file")) {
                throw FieldErrorsException.invalid(List.of(new FieldError("file", "INVALID_VALUE", "The image is damaged")));
            }
            // Any other refusal means our own Cloudinary settings are wrong
            throw e;
        } catch (RestClientException e) {
            // Cloudinary is down or too slow. A read timeout arrives here too
            log.warn("Cloudinary is unavailable: {}", e.toString());
            throw unavailable();
        }
        return storageKey;
    }

    public void deleteLogo(String storageKey) {
        // Also removes the copies that Cloudinary's delivery network keeps
        send("destroy", buildSignedForm(Map.of(
            "public_id", storageKey,
            "invalidate", "true")));
    }

    // Null when the account has no logo
    public String buildLogoUrl(String storageKey) {
        return storageKey == null ? null : IMAGE_URL.formatted(cloudinaryProperties.cloudName(), storageKey, FORMAT);
    }

    private void send(String action, MultiValueMap<String, Object> form) {
        restClient.post()
            .uri(API_URL, cloudinaryProperties.cloudName(), action)
            .contentType(MediaType.MULTIPART_FORM_DATA)
            .body(form)
            .retrieve()
            .toBodilessEntity();
    }

    // Cloudinary checks the signature: the SHA-1 of the sorted parameters followed by the secret
    private MultiValueMap<String, Object> buildSignedForm(Map<String, String> parameters) {
        Map<String, String> signed = new TreeMap<>(parameters);
        signed.put("timestamp", String.valueOf(Instant.now().getEpochSecond()));

        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        List<String> pairs = new ArrayList<>();
        for (Map.Entry<String, String> parameter : signed.entrySet()) {
            form.add(parameter.getKey(), parameter.getValue());
            pairs.add(parameter.getKey() + "=" + parameter.getValue());
        }
        form.add("api_key", cloudinaryProperties.apiKey());
        form.add("signature", hashSha1(String.join("&", pairs) + cloudinaryProperties.apiSecret()));
        return form;
    }

    private static String hashSha1(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java version has SHA-1", e);
        }
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Logo upload is temporarily unavailable. Please try again later");
    }
}
