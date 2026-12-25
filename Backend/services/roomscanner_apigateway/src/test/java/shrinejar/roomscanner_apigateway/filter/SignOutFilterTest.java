package shrinejar.roomscanner_apigateway.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
@Import(SignOutFilterTest.Routes.class)
class SignOutFilterTest {

    static final AtomicInteger calls = new AtomicInteger();
    static final HttpServer account = startStandIn();

    @LocalServerPort
    int port;
    @MockitoBean
    AccessTokenReader accessTokenReader;
    @MockitoBean
    RevokedTokenRepository revokedTokenRepository;

    @BeforeEach
    void resetCalls() {
        calls.set(0);
        when(accessTokenReader.readBearerToken(any())).thenReturn(Optional.empty());
    }

    @Test
    void revokesAGoodTokenThenForwards() throws Exception {
        returnTokenFor("Bearer good");

        assertEquals(204, signOut("Bearer good").statusCode());

        ArgumentCaptor<Duration> lifetime = ArgumentCaptor.forClass(Duration.class);
        verify(revokedTokenRepository).saveRevokedToken(eq("token-1"), eq("account-1"), lifetime.capture());
        assertTrue(lifetime.getValue().toSeconds() > 290 && lifetime.getValue().toSeconds() <= 301, lifetime.toString());
        assertEquals(1, calls.get());
    }

    @Test
    void forwardsWithoutAGoodToken() throws Exception {
        assertEquals(204, signOut(null).statusCode());
        assertEquals(204, signOut("Bearer expired-or-forged").statusCode());

        verifyNoInteractions(revokedTokenRepository);
        assertEquals(2, calls.get());
    }

    @Test
    void redisDownGives503AndDoesNotForward() throws Exception {
        returnTokenFor("Bearer good");
        doThrow(new RedisConnectionFailureException("down"))
                .when(revokedTokenRepository).saveRevokedToken(any(), any(), any());

        HttpResponse<String> reply = signOut("Bearer good");

        assertEquals(503, reply.statusCode());
        assertEquals("application/problem+json", reply.headers().firstValue("content-type").orElse(""));
        assertEquals(0, calls.get());
    }

    private void returnTokenFor(String authorization) {
        when(accessTokenReader.readBearerToken(authorization))
                .thenReturn(Optional.of(new AccessToken("token-1", "account-1", Instant.now().plusSeconds(300))));
    }

    private HttpResponse<String> signOut(String authorization) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/t"))
                .POST(HttpRequest.BodyPublishers.noBody());
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer startStandIn() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                calls.incrementAndGet();
                exchange.sendResponseHeaders(204, -1);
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
        RouterFunction<ServerResponse> buildStandInRoute(SignOutFilter signOutFilter) {
            return route("t").POST("/api/v1/t", http())
                    .before(uri("http://127.0.0.1:" + account.getAddress().getPort()))
                    .filter(signOutFilter)
                    .build();
        }
    }
}
