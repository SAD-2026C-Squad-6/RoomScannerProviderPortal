package shrinejar.roomscanner_apigateway.route;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
class AccountRoutesTest {

    private static final String AUTH = "/api/v1/auth";
    private static final String PROFILE = "/api/v1/account/me";

    static final List<String> received = new ArrayList<>();
    static volatile String receivedProviderId;
    static volatile String receivedSignature;
    static volatile int signInStatus = 200;
    static final HttpServer account = startStandIn();

    @LocalServerPort
    int port;
    @Autowired
    CircuitBreakerRegistry breakers;
    @MockitoBean
    AccessTokenReader accessTokenReader;
    @MockitoBean
    RevokedTokenRepository revokedTokenRepository;

    // Stands in for the registry: account-service is the stand-in above
    @DynamicPropertySource
    static void findAccount(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.discovery.client.simple.instances.account-service[0].uri",
                () -> "http://127.0.0.1:" + account.getAddress().getPort());
    }

    @BeforeEach
    void resetState() {
        received.clear();
        receivedProviderId = null;
        signInStatus = 200;
        breakers.circuitBreaker("login").reset();
    }

    @Test
    void forwardsEveryAuthPathWithItsBodyAndCookies() throws Exception {
        for (String name : List.of("form/register", "activate", "activate/resend", "sso/google/register", "refresh",
                "form/signin", "sso/google/signin", "signout")) {
            received.clear();
            HttpResponse<String> reply = send("POST", AUTH + "/" + name);

            assertEquals(200, reply.statusCode(), name);
            assertEquals(List.of("POST " + AUTH + "/" + name + " {\"a\":1} refresh-token=abc"), received);
            assertEquals("refresh-token=new", reply.headers().firstValue("set-cookie").orElse(""), name);
        }
    }

    @Test
    void forwardsNothingElse() throws Exception {
        assertEquals(404, send("GET", AUTH + "/form/signin").statusCode());
        assertEquals(404, send("POST", AUTH + "/anything-else").statusCode());
        assertEquals(404, send("POST", AUTH + "/refresh/more").statusCode());
        assertEquals(404, send("POST", PROFILE).statusCode());
        assertEquals(List.of(), received);
    }

    @Test
    void signOutListsTheTokenOnItsWay() throws Exception {
        when(accessTokenReader.readBearerToken("Bearer good"))
                .thenReturn(Optional.of(new AccessToken("token-1", "account-1", Instant.now().plusSeconds(600))));

        assertEquals(200, send("POST", AUTH + "/signout").statusCode());

        verify(revokedTokenRepository).saveRevokedToken(eq("token-1"), eq("account-1"), any(Duration.class));
        assertEquals(1, received.size());
    }

    @Test
    void profileReachesAccountWithTheProviderFromTheToken() throws Exception {
        when(accessTokenReader.readBearerToken("Bearer good"))
                .thenReturn(Optional.of(new AccessToken("token-1", "account-1", Instant.now().plusSeconds(600))));

        for (String method : List.of("GET", "PATCH")) {
            received.clear();
            receivedProviderId = null;

            assertEquals(200, send(method, PROFILE).statusCode(), method);
            assertEquals(List.of(method + " " + PROFILE + " {\"a\":1} refresh-token=abc"), received);
            assertEquals("account-1", receivedProviderId, method);   // not the client's own value
        }
    }

    @Test
    void aFiveMegabyteLogoReachesAccountUnchanged() throws Exception {
        when(accessTokenReader.readBearerToken("Bearer good"))
                .thenReturn(Optional.of(new AccessToken("token-1", "account-1", Instant.now().plusSeconds(600))));
        String body = "--b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.png\"\r\n\r\n"
                + "x".repeat(5 * 1024 * 1024) + "\r\n--b--\r\n";

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + PROFILE + "/logo"))
                .header("Content-Type", "multipart/form-data; boundary=b")
                .header("Authorization", "Bearer good")
                .PUT(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> reply = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, reply.statusCode());
        assertEquals(1, received.size());
        assertTrue(received.get(0).equals("PUT " + PROFILE + "/logo " + body + " null"), "the body was changed");
        assertEquals("account-1", receivedProviderId);
    }

    @Test
    void profileNeedsASignedInProvider() throws Exception {
        when(accessTokenReader.readBearerToken("Bearer good")).thenReturn(Optional.empty());

        assertEquals(401, send("GET", PROFILE).statusCode());
        assertEquals(401, send("PATCH", PROFILE).statusCode());
        assertEquals(401, send("PUT", PROFILE + "/logo").statusCode());
        assertEquals(List.of(), received);
    }

    @Test
    void theSubscriptionNeedsASignedInProvider() throws Exception {
        String subscription = PROFILE + "/subscription";
        when(accessTokenReader.readBearerToken("Bearer good")).thenReturn(Optional.empty());
        assertEquals(401, send("GET", subscription).statusCode());
        assertEquals(401, send("POST", subscription + "/checkout").statusCode());
        assertEquals(List.of(), received);

        when(accessTokenReader.readBearerToken("Bearer good"))
                .thenReturn(Optional.of(new AccessToken("token-1", "account-1", Instant.now().plusSeconds(600))));
        for (String request : List.of("GET " + subscription, "POST " + subscription + "/checkout")) {
            received.clear();
            receivedProviderId = null;

            assertEquals(200, send(request.split(" ")[0], request.split(" ")[1]).statusCode(), request);
            assertEquals(List.of(request + " {\"a\":1} refresh-token=abc"), received);
            assertEquals("account-1", receivedProviderId, request);   // not the client's own value
        }
    }

    // Stripe's signature covers the exact bytes, so nothing may be changed on the way
    @Test
    void stripeReachesAccountWithoutATokenAndUnchanged() throws Exception {
        String body = "{ \"name\" :\"Nhà nghỉ\",\n  \"a\": 1.0 }";
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/account/stripe/webhook"))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Stripe-Signature", "t=1,v1=a,v0=b")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> reply = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, reply.statusCode());
        assertEquals(List.of("POST /api/v1/account/stripe/webhook " + body + " null"), received);
        assertEquals("t=1,v1=a,v0=b", receivedSignature);
        assertEquals(404, send("GET", "/api/v1/account/stripe/webhook").statusCode());
    }

    @Test
    void bothSignInPathsShareOneBreaker() throws Exception {
        signInStatus = 503;
        for (int i = 0; i < 5; i++) {
            assertEquals(503, send("POST", AUTH + "/sso/google/signin").statusCode());
        }

        assertEquals(CircuitBreaker.State.OPEN, breakers.circuitBreaker("login").getState());
        assertEquals(503, send("POST", AUTH + "/form/signin").statusCode());
        assertEquals(5, received.size());   // the last request never reached Account
    }

    private HttpResponse<String> send(String method, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, HttpRequest.BodyPublishers.ofString("{\"a\":1}"))
                .header("Content-Type", "application/json")
                .header("Cookie", "refresh-token=abc")
                .header("Authorization", "Bearer good")
                .header("X-Provider-Id", "someone-else")
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer startStandIn() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                received.add(exchange.getRequestMethod() + " " + path + " "
                        + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8) + " "
                        + exchange.getRequestHeaders().getFirst("Cookie"));
                receivedProviderId = exchange.getRequestHeaders().getFirst("X-Provider-Id");
                receivedSignature = exchange.getRequestHeaders().getFirst("Stripe-Signature");
                exchange.getResponseHeaders().add("Set-Cookie", "refresh-token=new");
                exchange.sendResponseHeaders(path.endsWith("/signin") ? signInStatus : 200, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
