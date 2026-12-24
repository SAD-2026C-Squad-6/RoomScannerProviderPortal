package shrinejar.roomscanner_apigateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.cloud.gateway.server.mvc.filter.BeforeFilterFunctions.uri;
import static org.springframework.cloud.gateway.server.mvc.filter.LoadBalancerFilterFunctions.lb;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static shrinejar.roomscanner_apigateway.filter.LoginCircuitBreaker.buildLoginBreaker;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "resilience4j.circuitbreaker.instances.login.sliding-window-size=4",
        "resilience4j.circuitbreaker.instances.login.minimum-number-of-calls=4",
        "resilience4j.circuitbreaker.instances.login.wait-duration-in-open-state=2s",
        "resilience4j.circuitbreaker.instances.login.permitted-number-of-calls-in-half-open-state=2",
        "spring.http.clients.read-timeout=1s",
        "app.rate-limit.capacity=1000"})
@Import(LoginCircuitBreakerTest.Routes.class)
class LoginCircuitBreakerTest {

    static final AtomicInteger calls = new AtomicInteger();
    static volatile int status = 200;
    static volatile long delayMillis = 0;
    static volatile String threadOfForward = "";
    static final HttpServer account = startStandIn();

    @LocalServerPort
    int port;
    @Autowired
    CircuitBreakerRegistry registry;

    @BeforeEach
    void resetState() {
        calls.set(0);
        status = 200;
        delayMillis = 0;
        breaker().reset();
    }

    @Test
    void wrongPasswordsNeverOpenTheCircuit() throws Exception {
        status = 401;
        for (int i = 0; i < 10; i++) {
            assertEquals(401, send("/api/v1/t").statusCode());
        }
        assertEquals(10, calls.get());
        assertEquals(CircuitBreaker.State.CLOSED, breaker().getState());
        assertTrue(threadOfForward.startsWith("http-nio"), "forwarded on another thread: " + threadOfForward);
    }

    @Test
    void opensAfterFailuresThenStopsCallingThenRecovers() throws Exception {
        status = 500;
        for (int i = 0; i < 4; i++) {
            assertEquals(503, send("/api/v1/t").statusCode());
        }
        HttpResponse<String> refused = send("/api/v1/t");
        System.out.println("REPLY WHILE OPEN " + refused.statusCode() + " "
                + refused.headers().firstValue("content-type").orElse("") + " " + refused.body());
        assertEquals(4, calls.get());                     // the fifth request never reached the service
        assertEquals(CircuitBreaker.State.OPEN, breaker().getState());

        status = 200;
        Thread.sleep(2200);
        assertEquals(200, send("/api/v1/t").statusCode());
        assertEquals(200, send("/api/v1/t").statusCode());
        assertEquals(CircuitBreaker.State.CLOSED, breaker().getState());
    }

    @Test
    void slowReplyCountsAsAFailure() throws Exception {
        delayMillis = 3000;
        long start = System.currentTimeMillis();
        assertEquals(503, send("/api/v1/t").statusCode());
        System.out.println("SLOW gave up after ms " + (System.currentTimeMillis() - start));
        assertEquals(1, breaker().getMetrics().getNumberOfFailedCalls());
    }

    @Test
    void stoppedServiceAndMissingServiceGive503() throws Exception {
        assertEquals(503, send("/api/v1/stopped").statusCode());
        assertEquals(503, send("/api/v1/nobody").statusCode());
        assertEquals(2, breaker().getMetrics().getNumberOfFailedCalls());
    }

    private CircuitBreaker breaker() {
        return registry.circuitBreaker("login");
    }

    private HttpResponse<String> send(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer startStandIn() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                calls.incrementAndGet();
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                exchange.sendResponseHeaders(status, -1);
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
        RouterFunction<ServerResponse> buildStandInRoute() {
            return route("t").GET("/api/v1/t", http())
                    .before(uri("http://127.0.0.1:" + account.getAddress().getPort()))
                    .filter(buildLoginBreaker())
                    .filter((request, next) -> {
                        threadOfForward = Thread.currentThread().getName();
                        return next.handle(request);
                    })
                    .build();
        }

        @Bean
        RouterFunction<ServerResponse> buildStoppedRoute() {
            return route("stopped").GET("/api/v1/stopped", http())
                    .before(uri("http://127.0.0.1:1"))
                    .filter(buildLoginBreaker())
                    .build();
        }

        @Bean
        RouterFunction<ServerResponse> buildMissingRoute() {
            return route("nobody").GET("/api/v1/nobody", http())
                    .filter(buildLoginBreaker())
                    .filter(lb("nobody"))
                    .build();
        }
    }
}
