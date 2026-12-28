package shrinejar.roomscanner_bookingservice.shard;

import java.io.IOException;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** API calls run on the shard of the signed-in provider (X-Provider-Id, set by the gateway from the access token). */
@Component
class ProviderShardFilter extends OncePerRequestFilter {

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		var providerId = request.getHeader("X-Provider-Id");
		if (providerId == null || providerId.isBlank()) {
			chain.doFilter(request, response); // the controller answers 401 for a missing provider
			return;
		}
		try (var scope = Shards.use(Shards.shardOf(providerId))) {
			chain.doFilter(request, response);
		}
	}
}
