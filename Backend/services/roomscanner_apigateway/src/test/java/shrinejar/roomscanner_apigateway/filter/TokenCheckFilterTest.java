package shrinejar.roomscanner_apigateway.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.web.servlet.function.RequestPredicates.path;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

import shrinejar.roomscanner_apigateway.filter.token.AccessToken;
import shrinejar.roomscanner_apigateway.filter.token.AccessTokenReader;
import shrinejar.roomscanner_apigateway.filter.token.RevokedTokenRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TokenCheckFilterTest.Routes.class)
class TokenCheckFilterTest {

    static final AtomicInteger calls = new AtomicInteger();
    static volatile Headers received;
    static volatile String receivedBody;
    static volatile String receivedQuery;
    static final HttpServer service = startStandIn();

    @LocalServerPort
    int port;
    @MockitoBean
    AccessTokenReader accessTokenReader;
    @MockitoBean
    RevokedTokenRepository revokedTokenRepository;

    @BeforeEach
    void resetService() {
        calls.set(0);
        received = null;
        when(accessTokenReader.readBearerToken(any())).thenReturn(Optional.empty());
        when(accessTokenReader.readBearerToken("Bearer good"))
                .thenReturn(Optional.of(new AccessToken("token-1", "account-1", Instant.now().plusSeconds(300))));
    }

    @Test
    void tellsTheServiceWhoIsCallingAndKeepsTheRequest() throws Exception {
        HttpResponse<String> reply = post("/api/v1/t?page=2", "Bearer good", "someone-else");

        assertEquals(200, reply.statusCode());
        assertEquals(List.of("account-1"), received.get("X-Provider-Id"));   // replaced, not added to
        assertNull(received.get("Authorization"));
        assertEquals("{\"name\":\"Room 1\"}", receivedBody);
        assertEquals("page=2", receivedQuery);
    }

    @Test
    void refusesAMissingOrBadToken() throws Exception {
        assertEquals(401, post("/api/v1/t", null, "account-1").statusCode());
        assertEquals(401, post("/api/v1/t", "Bearer bad", null).statusCode());

        verifyNoInteractions(revokedTokenRepository);
        assertEquals(0, calls.get());
    }

    @Test
    void refusesASignedOutToken() throws Exception {
        when(revokedTokenRepository.existsRevokedToken("token-1")).thenReturn(true);

        assertEquals(401, post("/api/v1/t", "Bearer good", null).statusCode());
        assertEquals(0, calls.get());
    }

    @Test
    void redisDownGives503AndLetsNothingThrough() throws Exception {
        when(revokedTokenRepository.existsRevokedToken("token-1"))
                .thenThrow(new RedisConnectionFailureException("down"));

        assertEquals(503, post("/api/v1/t", "Bearer good", null).statusCode());
        assertEquals(0, calls.get());
    }

    @Test
    void openRoutesNeverPassOnAClientsProviderId() throws Exception {
        assertEquals(200, post("/api/v1/open", null, "someone-else").statusCode());
        assertNull(received.get("X-Provider-Id"));
    }

    private HttpResponse<String> post(String path, String authorization, String providerId) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"name\":\"Room 1\"}"));
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        if (providerId != null) {
            request.header("x-provider-id", providerId);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer startStandIn() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                calls.incrementAndGet();
                received = exchange.getRequestHeaders();
                receivedQuery = exchange.getRequestURI().getQuery();
                receivedBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @TestConfiguration
    static class Routes {

        @Bean
        RouterFunction<ServerResponse> buildProtectedRoute(TokenCheckFilter tokenCheckFilter) {
            return route("t").route(path("/api/v1/t"), http())
                    .before(uri("http://127.0.0.1:" + service.getAddress().getPort()))
                    .filter(tokenCheckFilter)
                    .build();
        }

        @Bean
        RouterFunction<ServerResponse> buildOpenRoute() {
            return route("open").route(path("/api/v1/open"), http())
                    .before(uri("http://127.0.0.1:" + service.getAddress().getPort()))
                    .build();
        }
    }
}
