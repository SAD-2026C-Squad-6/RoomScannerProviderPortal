package shrinejar.roomscanner_bookingservice.shard;

import java.util.List;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.zaxxer.hikari.HikariDataSource;

/** One connection pool per Booking shard, each brought to the current schema by Flyway at start. */
@Configuration
class ShardConfig {

	@Bean
	DataSource dataSource(@Value("${booking.shards.urls}") List<String> urls, @Value("${booking.shards.user}") String user,
			@Value("${booking.shards.password}") String password) {
		if (urls.size() != Shards.COUNT) throw new IllegalStateException("booking.shards.urls needs " + Shards.COUNT + " URLs");
		List<DataSource> shards = new java.util.ArrayList<>();
		for (int i = 0; i < urls.size(); i++) {
			var pool = new HikariDataSource();
			pool.setPoolName("booking-shard-" + i);
			pool.setJdbcUrl(urls.get(i));
			pool.setUsername(user);
			pool.setPassword(password);
			// a down shard must fail fast so its breaker can open: not Hikari's 30 s wait
			pool.setConnectionTimeout(3000);
			pool.setValidationTimeout(2000);
			pool.addDataSourceProperty("socketTimeout", "15");
			// shortcut: a shard that is down at start stops the service from starting; migrate it later instead
			// once shards run on separate hosts.
			Flyway.configure().dataSource(pool).baselineOnMigrate(true).baselineVersion("1").load().migrate();
			shards.add(pool);
		}
		return new ShardedDataSource(shards);
	}
}
