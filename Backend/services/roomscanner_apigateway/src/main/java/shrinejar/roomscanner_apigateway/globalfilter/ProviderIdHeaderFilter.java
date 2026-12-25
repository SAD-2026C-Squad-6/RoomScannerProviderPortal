package shrinejar.roomscanner_apigateway.globalfilter;

import static shrinejar.roomscanner_apigateway.filter.TokenCheckFilter.PROVIDER_ID_HEADER;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Only the gateway may say who is calling, so a client's own X-Provider-Id is hidden from every route. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
class ProviderIdHeaderFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        chain.doFilter(hideProviderId(request), response);
    }

    private static HttpServletRequest hideProviderId(HttpServletRequest request) {
        return new HttpServletRequestWrapper(request) {
            @Override
            public String getHeader(String name) {
                return PROVIDER_ID_HEADER.equalsIgnoreCase(name) ? null : super.getHeader(name);
            }

            @Override
            public Enumeration<String> getHeaders(String name) {
                return PROVIDER_ID_HEADER.equalsIgnoreCase(name) ? Collections.emptyEnumeration() : super.getHeaders(name);
            }

            @Override
            public Enumeration<String> getHeaderNames() {
                List<String> names = Collections.list(super.getHeaderNames());
                names.removeIf(PROVIDER_ID_HEADER::equalsIgnoreCase);
                return Collections.enumeration(names);
            }
        };
    }
}
