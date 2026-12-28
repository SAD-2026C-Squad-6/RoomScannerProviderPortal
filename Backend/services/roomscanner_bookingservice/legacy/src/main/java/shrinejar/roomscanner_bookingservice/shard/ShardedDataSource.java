package shrinejar.roomscanner_bookingservice.shard;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import javax.sql.DataSource;

import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;

/**
 * Hands out connections from the shard chosen with {@link Shards}. Each shard has its own circuit breaker: after
 * half of the last 10 tries (at least 5) failed to get a connection, that shard is refused at once for 10 s, then
 * one try probes it. Providers on the other shard are not affected. Booking answers a refused call with its 503.
 */
class ShardedDataSource extends AbstractRoutingDataSource {

	static final CircuitBreakerConfig BREAKER = CircuitBreakerConfig.custom()
			.slidingWindowSize(10)
			.minimumNumberOfCalls(5)
			.failureRateThreshold(50)
			.waitDurationInOpenState(Duration.ofSeconds(10))
			.permittedNumberOfCallsInHalfOpenState(1)
			.build();

	private final Map<Integer, CircuitBreaker> breakers = new HashMap<>();

	ShardedDataSource(List<DataSource> shards) {
		Map<Object, Object> targets = new HashMap<>();
		for (int i = 0; i < shards.size(); i++) {
			targets.put(i, shards.get(i));
			breakers.put(i, CircuitBreaker.of("booking-shard-" + i, BREAKER));
		}
		setTargetDataSources(targets);
		setLenientFallback(false);
		afterPropertiesSet();
	}

	@Override
	protected Object determineCurrentLookupKey() {
		var shard = Shards.current();
		if (shard == null) throw new IllegalStateException("No Booking shard chosen: wrap the call in Shards.on or Shards.forProvider");
		return shard;
	}

	@Override
	public Connection getConnection() throws SQLException {
		return guarded(super::getConnection);
	}

	@Override
	public Connection getConnection(String username, String password) throws SQLException {
		return guarded(() -> super.getConnection(username, password));
	}

	CircuitBreaker breaker(int shard) {
		return breakers.get(shard);
	}

	private Connection guarded(Callable<Connection> connect) throws SQLException {
		int shard = (Integer) determineCurrentLookupKey();
		try {
			return breakers.get(shard).executeCallable(connect);
		} catch (CallNotPermittedException e) {
			throw new SQLTransientConnectionException("Booking shard " + shard + " is unavailable (circuit open)", e);
		} catch (SQLException | RuntimeException e) {
			throw e;
		} catch (Exception e) {
			throw new SQLException(e);
		}
	}
}
