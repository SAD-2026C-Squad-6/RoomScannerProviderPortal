package shrinejar.roomscanner_apigateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.filter.LoadBalancerFilterFunctions.lb;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"eureka.client.enabled=false", "spring.http.clients.read-timeout=1s"})
@Import(UnavailableServiceTest.Routes.class)
class UnavailableServiceTest {

    static final HttpServer service = startStandIn();

    @LocalServerPort
    int port;

    @Test
    void noInstanceRegisteredGives503() throws Exception {
        assertCleanUnavailable(send("/api/v1/nobody"));
    }

    @Test
    void stoppedServiceGives503() throws Exception {
        assertCleanUnavailable(send("/api/v1/stopped"));
    }

    @Test
    void slowServiceGives503() throws Exception {
        assertCleanUnavailable(send("/api/v1/slow"));
    }

    @Test
    void theServicesOwnErrorIsPassedOn() throws Exception {
        HttpResponse<String> reply = send("/api/v1/broken");

        assertEquals(500, reply.statusCode());
        assertEquals("from the service", reply.body());
    }

    private void assertCleanUnavailable(HttpResponse<String> reply) {
        assertEquals(503, reply.statusCode());
        assertEquals("application/problem+json", reply.headers().firstValue("content-type").orElse(""));
        assertTrue(reply.body().contains("The service is temporarily unavailable. Try again shortly."), reply.body());
    }

    private HttpResponse<String> send(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer startStandIn() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                if (exchange.getRequestURI().getPath().endsWith("/slow")) {
                    try {
                        Thread.sleep(3000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                byte[] body = "from the service".getBytes();
                exchange.sendResponseHeaders(500, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.setExecutor(Executors.newCachedThreadPool());
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @TestConfiguration
    static class Routes {

        @Bean
        RouterFunction<ServerResponse> buildMissingRoute() {
            return route("nobody").GET("/api/v1/nobody", http()).filter(lb("nobody")).build();
        }

        @Bean
        RouterFunction<ServerResponse> buildStoppedRoute() {
            return route("stopped").GET("/api/v1/stopped", http()).before(uri("http://127.0.0.1:1")).build();
        }

        @Bean
        RouterFunction<ServerResponse> buildStandInRoute() {
            return route("stand-in").GET("/api/v1/slow", http()).GET("/api/v1/broken", http())
                    .before(uri("http://127.0.0.1:" + service.getAddress().getPort()))
                    .build();
        }
    }
}
