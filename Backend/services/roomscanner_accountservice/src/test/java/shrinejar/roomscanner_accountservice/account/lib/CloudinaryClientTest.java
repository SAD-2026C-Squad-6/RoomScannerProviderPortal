package shrinejar.roomscanner_accountservice.account.lib;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import shrinejar.roomscanner_accountservice.account.config.CloudinaryProperties;
import shrinejar.roomscanner_accountservice.shared.FieldErrorsException;

/** The real client against a fake Cloudinary. */
class CloudinaryClientTest {

    private static final String UPLOAD_URL = "https://api.cloudinary.com/v1_1/my-cloud/image/upload";
    private static final byte[] IMAGE = "image-bytes".getBytes(StandardCharsets.UTF_8);

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer cloudinary = MockRestServiceServer.bindTo(builder).build();
    private final CloudinaryClient client = new CloudinaryClient(new CloudinaryProperties("my-cloud", "my-key", "my-secret"), builder);

    private String sentBody;

    @Test
    void uploadsASignedImageThatIsResizedBeforeItIsStored() throws Exception {
        cloudinary.expect(requestTo(UPLOAD_URL)).andExpect(method(HttpMethod.POST))
            .andExpect(request -> sentBody = ((MockClientHttpRequest) request).getBodyAsString())
            .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        String key = client.uploadLogo(IMAGE);

        assertThat(key).matches("provider-logos/[0-9a-f-]{36}");
        assertThat(sentBody).contains("image-bytes").doesNotContain("my-secret");
        assertThat(readField("public_id")).isEqualTo(key);
        assertThat(readField("asset_folder")).isEqualTo("provider-logos");
        assertThat(readField("api_key")).isEqualTo("my-key");
        assertThat(readField("signature")).isEqualTo(sha1("asset_folder=provider-logos&format=webp&public_id=" + key + "&timestamp=" + readField("timestamp")
            + "&transformation=c_limit,h_256,q_80,w_256" + "my-secret"));
    }

    @Test
    void deletesASignedKey() throws Exception {
        cloudinary.expect(requestTo("https://api.cloudinary.com/v1_1/my-cloud/image/destroy")).andExpect(method(HttpMethod.POST))
            .andExpect(request -> sentBody = ((MockClientHttpRequest) request).getBodyAsString())
            .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        client.deleteLogo("provider-logos/old");

        assertThat(readField("signature")).isEqualTo(
            sha1("invalidate=true&public_id=provider-logos/old&timestamp=" + readField("timestamp") + "my-secret"));
    }

    @Test
    void aDamagedImageIsAFieldError() {
        cloudinary.expect(requestTo(UPLOAD_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
            .contentType(MediaType.APPLICATION_JSON).body("{\"error\":{\"message\":\"Invalid image file\"}}"));

        assertThatThrownBy(() -> client.uploadLogo(IMAGE)).isInstanceOfSatisfying(FieldErrorsException.class,
            e -> assertThat(e.getErrors().get(0).field()).isEqualTo("file"));
    }

    @Test
    void wrongKeysAreOurOwnProblem() {
        cloudinary.expect(requestTo(UPLOAD_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> client.uploadLogo(IMAGE)).isInstanceOf(HttpClientErrorException.class);
    }

    @Test
    void anOutageIsUnavailable() {
        cloudinary.expect(requestTo(UPLOAD_URL)).andRespond(withServerError());
        cloudinary.expect(requestTo(UPLOAD_URL)).andRespond(withException(new SocketTimeoutException("too slow")));

        assertUnavailable(client);
        assertUnavailable(client);
    }

    @Test
    void missingKeysAreUnavailableWithoutACall() {
        assertUnavailable(new CloudinaryClient(new CloudinaryProperties("my-cloud", "my-key", ""), builder));
        cloudinary.verify();
    }

    @Test
    void buildsThePublicUrl() {
        assertThat(client.buildLogoUrl("provider-logos/abc"))
            .isEqualTo("https://res.cloudinary.com/my-cloud/image/upload/provider-logos/abc.webp");
        assertThat(client.buildLogoUrl(null)).isNull();
    }

    private static void assertUnavailable(CloudinaryClient client) {
        assertThatThrownBy(() -> client.uploadLogo(IMAGE)).isInstanceOfSatisfying(ResponseStatusException.class,
            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    // The value of one part of the multipart body
    private String readField(String name) {
        Matcher part = Pattern.compile("name=\"" + name + "\"\\r\\n(?:[^\\r]+\\r\\n)*\\r\\n([^\\r]*)\\r\\n").matcher(sentBody);
        assertThat(part.find()).as(name).isTrue();
        return part.group(1);
    }

    private static String sha1(String text) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(text.getBytes(StandardCharsets.UTF_8)));
    }
}
