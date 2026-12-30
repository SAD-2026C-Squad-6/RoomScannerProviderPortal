package shrinejar.roomscanner_apigateway.route;

import static org.springframework.cloud.gateway.server.mvc.filter.LoadBalancerFilterFunctions.lb;
import static org.springframework.cloud.gateway.server.mvc.handler.GatewayRouterFunctions.route;
import static org.springframework.cloud.gateway.server.mvc.handler.HandlerFunctions.http;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

import shrinejar.roomscanner_apigateway.filter.TokenCheckFilter;

/** The routes to the Catalogue and Search Service. Only the paths listed here can be reached through the gateway. */
@Configuration
class CatalogueRoutes {

    private static final String SERVICE = "catalogue-service";
    private static final String CATALOGUE = "/api/v1/catalogue";
    private static final String SEARCH = "/api/v1/search";
    private static final String RATINGS = "/api/v1/ratings";

    // The choices for the forms (cities, room types, amenities): the same for everyone, so no sign-in
    @Bean
    RouterFunction<ServerResponse> buildReferenceDataRoute() {
        return route("reference-data")
                .GET(CATALOGUE + "/reference-data", http())
                .filter(lb(SERVICE))
                .build();
    }

    // Only for a signed-in provider
    @Bean
    RouterFunction<ServerResponse> buildCatalogueRoute(TokenCheckFilter tokenCheckFilter) {
        return route("catalogue")
                // Branches
                .POST(CATALOGUE + "/branches", http())
                .GET(CATALOGUE + "/branches", http())
                .GET(CATALOGUE + "/branches/{branchId}", http())
                .PUT(CATALOGUE + "/branches/{branchId}", http())
                // Rooms
                .POST(CATALOGUE + "/branches/{branchId}/rooms", http())
                .GET(CATALOGUE + "/rooms", http())
                .GET(CATALOGUE + "/rooms/{roomId}", http())
                .PATCH(CATALOGUE + "/rooms/{roomId}", http())
                .POST(CATALOGUE + "/rooms/{roomId}/archive", http())
                .GET(CATALOGUE + "/archived-rooms", http())
                .GET(CATALOGUE + "/archived-rooms/{roomId}", http())
                // Room images
                .POST(CATALOGUE + "/rooms/{roomId}/images", http())
                .GET(CATALOGUE + "/rooms/{roomId}/images", http())
                .PUT(CATALOGUE + "/rooms/{roomId}/images/order", http())
                .DELETE(CATALOGUE + "/rooms/{roomId}/images/{imageId}", http())
                // Search and ratings
                .GET(SEARCH, http())
                .GET(RATINGS, http())
                .filter(tokenCheckFilter)
                .filter(lb(SERVICE))
                .build();
    }
}
