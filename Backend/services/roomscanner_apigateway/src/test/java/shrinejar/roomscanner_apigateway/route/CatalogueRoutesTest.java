package shrinejar.roomscanner_apigateway.route;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import shrinejar.roomscanner_apigateway.filter.token.AccessToken;
import shrinejar.roomscanner_apigateway.filter.token.AccessTokenReader;
import shrinejar.roomscanner_apigateway.filter.token.RevokedTokenRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"eureka.client.enabled=false", "app.rate-limit.capacity=1000"})
class CatalogueRoutesTest {

    private static final String CATALOGUE = "/api/v1/catalogue";

    static final List<String> received = new ArrayList<>();
    static volatile String receivedProviderId;
    static volatile String receivedKey;
    static final HttpServer catalogue = startStandIn();

    @LocalServerPort
    int port;
    @MockitoBean
    AccessTokenReader accessTokenReader;
    @MockitoBean
    RevokedTokenRepository revokedTokenRepository;

    // Stands in for the registry: catalogue-service is the stand-in above
    @DynamicPropertySource
    static void findCatalogue(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.discovery.client.simple.instances.catalogue-service[0].uri",
                () -> "http://127.0.0.1:" + catalogue.getAddress().getPort());
    }

    @BeforeEach
    void resetState() {
        received.clear();
        receivedProviderId = null;
        when(accessTokenReader.readBearerToken("Bearer good"))
                .thenReturn(Optional.of(new AccessToken("token-1", "account-1", Instant.now().plusSeconds(600))));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "POST /catalogue/branches", "GET /catalogue/branches",
            "GET /catalogue/branches/b1", "PUT /catalogue/branches/b1",
            "POST /catalogue/branches/b1/rooms", "GET /catalogue/rooms",
            "GET /catalogue/rooms/r1", "PATCH /catalogue/rooms/r1", "POST /catalogue/rooms/r1/archive",
            "GET /catalogue/archived-rooms", "GET /catalogue/archived-rooms/r1",
            "POST /catalogue/rooms/r1/images", "GET /catalogue/rooms/r1/images",
            "PUT /catalogue/rooms/r1/images/order", "DELETE /catalogue/rooms/r1/images/i1",
            "GET /search", "GET /ratings"})
    void needsASignedInProvider(String endpoint) throws Exception {
        String method = endpoint.split(" ")[0];
        String path = "/api/v1" + endpoint.split(" ")[1];

        assertEquals(401, send(method, path, null).statusCode());
        assertEquals(List.of(), received);

        assertEquals(200, send(method, path, "Bearer good").statusCode());
        assertEquals(List.of(method + " " + path + " {\"a\":1}"), received);
        assertEquals("account-1", receivedProviderId);   // not the client's own value
    }

    @Test
    void referenceDataNeedsNoSignIn() throws Exception {
        assertEquals(200, send("GET", CATALOGUE + "/reference-data", null).statusCode());
        assertEquals(List.of("GET " + CATALOGUE + "/reference-data {\"a\":1}"), received);
        assertNull(receivedProviderId);   // the client's own value is dropped
    }

    // The deployed website has another address than the gateway, so its browser first asks which headers it may send
    @Test
    void theWebsiteCanSendAnIdempotencyKey() throws Exception {
        URI branches = URI.create("http://localhost:" + port + CATALOGUE + "/branches");
        HttpRequest question = HttpRequest.newBuilder(branches)
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type,idempotency-key")
                .build();
        HttpResponse<Void> answer = HttpClient.newHttpClient().send(question, HttpResponse.BodyHandlers.discarding());
        assertEquals(200, answer.statusCode());
        assertTrue(answer.headers().firstValue("Access-Control-Allow-Headers").orElse("").contains("idempotency-key"));

        HttpRequest create = HttpRequest.newBuilder(branches)
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .header("Origin", "http://localhost:5173")
                .header("Authorization", "Bearer good")
                .header("Idempotency-Key", "key-1")
                .build();
        assertEquals(200, HttpClient.newHttpClient().send(create, HttpResponse.BodyHandlers.discarding()).statusCode());
        assertEquals("key-1", receivedKey);
    }

    @Test
    void forwardsNothingElse() throws Exception {
        assertEquals(404, send("DELETE", CATALOGUE + "/branches/b1", "Bearer good").statusCode());
        assertEquals(404, send("GET", CATALOGUE + "/rooms/r1/anything-else", "Bearer good").statusCode());
        assertEquals(404, send("GET", CATALOGUE + "/images/r1/i1/thumb", "Bearer good").statusCode());
        assertEquals(404, send("POST", "/dev/booking-replies/rooms/r1/sellable", "Bearer good").statusCode());
        assertEquals(List.of(), received);
    }

    // A cursor may hold signs that mean something in an address, so it must arrive as it was sent
    @Test
    void passesTheQueryOnUnchanged() throws Exception {
        for (String path : List.of("/api/v1/ratings?scope=OVERALL%2CROOM&commentsCursor=a%2Bb%2F%3D",
                "/api/v1/search?term=Nh%C3%A0%20ngh%E1%BB%89&amenities=FREE_WIFI&amenities=TV")) {
            received.clear();
            assertEquals(200, send("GET", path, "Bearer good").statusCode());
            assertEquals(List.of("GET " + path + " {\"a\":1}"), received);
        }
    }

    @Test
    void aFiveMegabyteImageReachesCatalogueUnchanged() throws Exception {
        String body = "--b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.png\"\r\n\r\n"
                + "x".repeat(5 * 1024 * 1024) + "\r\n--b--\r\n";
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + CATALOGUE + "/rooms/r1/images"))
                .header("Content-Type", "multipart/form-data; boundary=b")
                .header("Authorization", "Bearer good")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        assertEquals(200, HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).statusCode());
        assertEquals(1, received.size());
        assertTrue(received.get(0).equals("POST " + CATALOGUE + "/rooms/r1/images " + body), "the body was changed");
    }

    private HttpResponse<String> send(String method, String path, String authorization) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, HttpRequest.BodyPublishers.ofString("{\"a\":1}"))
                .header("Content-Type", "application/json")
                .header("X-Provider-Id", "someone-else");
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer startStandIn() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                received.add(exchange.getRequestMethod() + " " + exchange.getRequestURI() + " "
                        + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                receivedProviderId = exchange.getRequestHeaders().getFirst("X-Provider-Id");
                receivedKey = exchange.getRequestHeaders().getFirst("Idempotency-Key");
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
