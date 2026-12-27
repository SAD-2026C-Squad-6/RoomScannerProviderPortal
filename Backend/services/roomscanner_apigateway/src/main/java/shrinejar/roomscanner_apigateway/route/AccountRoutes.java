package shrinejar.roomscanner_apigateway.route;

import static org.springframework.cloud.gateway.server.mvc.filter.LoadBalancerFilterFunctions.lb;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;
import static shrinejar.roomscanner_apigateway.filter.LoginCircuitBreaker.buildLoginBreaker;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

import shrinejar.roomscanner_apigateway.filter.SignOutFilter;
import shrinejar.roomscanner_apigateway.filter.TokenCheckFilter;

/** The routes to the Account Service. Only the paths listed here can be reached through the gateway. */
@Configuration
class AccountRoutes {

    private static final String SERVICE = "account-service";
    private static final String AUTH = "/api/v1/auth";
    private static final String ACCOUNT = "/api/v1/account";

    // Sign-up, activation and token refresh: forwarded as they are
    @Bean
    RouterFunction<ServerResponse> buildAccountRoute() {
        return route("account")
                .POST(AUTH + "/form/register", http())
                .POST(AUTH + "/activate", http())
                .POST(AUTH + "/activate/resend", http())
                .POST(AUTH + "/sso/google/register", http())
                .POST(AUTH + "/refresh", http())
                .filter(lb(SERVICE))
                .build();
    }

    // The breaker is listed before lb, so it also covers "no Account instance is registered"
    @Bean
    RouterFunction<ServerResponse> buildSignInRoute() {
        return route("sign-in")
                .POST(AUTH + "/form/signin", http())
                .POST(AUTH + "/sso/google/signin", http())
                .filter(buildLoginBreaker())
                .filter(lb(SERVICE))
                .build();
    }

    @Bean
    RouterFunction<ServerResponse> buildSignOutRoute(SignOutFilter signOutFilter) {
        return route("sign-out")
                .POST(AUTH + "/signout", http())
                .filter(signOutFilter)
                .filter(lb(SERVICE))
                .build();
    }

    // Called by Stripe, which has no access token. Account checks Stripe's signature instead
    @Bean
    RouterFunction<ServerResponse> buildStripeRoute() {
        return route("stripe")
                .POST(ACCOUNT + "/stripe/webhook", http())
                .filter(lb(SERVICE))
                .build();
    }

    // Only for a signed-in provider
    @Bean
    RouterFunction<ServerResponse> buildProfileRoute(TokenCheckFilter tokenCheckFilter) {
        return route("profile")
                .GET(ACCOUNT + "/me", http())
                .PATCH(ACCOUNT + "/me", http())
                .PUT(ACCOUNT + "/me/logo", http())
                .GET(ACCOUNT + "/me/subscription", http())
                .POST(ACCOUNT + "/me/subscription/checkout", http())
                .filter(tokenCheckFilter)
                .filter(lb(SERVICE))
                .build();
    }
}
