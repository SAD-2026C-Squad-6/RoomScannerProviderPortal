package shrinejar.roomscanner_apigateway;

import static org.springframework.cloud.gateway.server.mvc.filter.LoadBalancerFilterFunctions.lb;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static org.springframework.web.servlet.function.RequestPredicates.path;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

@Configuration
class AccountServiceRouteConfig {

    @Bean
    RouterFunction<ServerResponse> buildAccountRoute() {
        return route("account-service")
            .route(path("/api/v1/auth/**"), http())
            .filter(lb("account-service"))
            .build();
    }
}
