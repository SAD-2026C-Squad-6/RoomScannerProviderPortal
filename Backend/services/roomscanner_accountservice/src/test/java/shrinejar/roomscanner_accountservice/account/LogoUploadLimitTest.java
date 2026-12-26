package shrinejar.roomscanner_accountservice.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import shrinejar.roomscanner_accountservice.shared.GlobalExceptionHandler;

/** The upload limits on a real server with the real settings, without the databases. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"eureka.client.enabled=false",
    "ACCOUNT_REDIS_PASS=test", "ACCOUNT_DB_USER=test", "ACCOUNT_DB_PASS=test",
    "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration"})
class LogoUploadLimitTest {

    private static final int MB = 1024 * 1024;
    private static final UUID ACCOUNT_ID = UUID.randomUUID();

    @LocalServerPort
    int port;
    @MockitoBean
    AccountInternalApi accountInternalApi;

    @Test
    void fiveMegabytesAreAccepted() throws Exception {
        assertThat(upload("file", 5 * MB).statusCode()).isEqualTo(200);
        verify(accountInternalApi).updateLogo(eq(ACCOUNT_ID), any());
    }

    @Test
    void moreIsTooLarge() throws Exception {
        assertThat(upload("file", 5 * MB + 1).statusCode()).isEqualTo(413);
        // Far too large still gets an answer and not a broken connection
        assertThat(upload("file", 15 * MB).statusCode()).isEqualTo(413);
        verifyNoInteractions(accountInternalApi);
    }

    @Test
    void theFileIsRequired() throws Exception {
        assertThat(upload("picture", 10).statusCode()).isEqualTo(400);
        verifyNoInteractions(accountInternalApi);
    }

    private HttpResponse<String> upload(String partName, int size) throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--b\r\nContent-Disposition: form-data; name=\"" + partName + "\"; filename=\"a.png\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.writeBytes(new byte[size]);
        body.writeBytes("\r\n--b--\r\n".getBytes(StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/account/me/logo"))
            .header("Content-Type", "multipart/form-data; boundary=b")
            .header("X-Provider-Id", ACCOUNT_ID.toString())
            .PUT(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
            .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import({AccountController.class, GlobalExceptionHandler.class})
    static class App {}
}
