package shrinejar.roomscanner_bookingservice.shared.config;

import java.util.LinkedHashMap;
import java.util.Map;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;

import com.zaxxer.hikari.HikariDataSource;

@Configuration
@EnableConfigurationProperties(DatabaseProperties.class)
class DatabaseConfigs {

    // ---------- Booking shards ----------
    @Bean
    Map<Short, DataSource> bookingDBDataSources(DatabaseProperties dbProps) {
        Map<Short, DataSource> shards = new LinkedHashMap<>();

        // Create a connection pool for each shard and apply the starter schema if needed
        for (short i = 0; i < dbProps.shardUrls().size(); i++) {
            HikariDataSource pool = createHikariPool(dbProps.shardUrls().get(i), dbProps, "shard-" + i + "-pool");
            migrate(pool, "classpath:db/migration/booking_shards");
            shards.put(i, pool);
        }

        return shards;
    }

    @Bean
    Map<Short, JdbcClient> bookingDBClients(@Qualifier("bookingDBDataSources") Map<Short, DataSource> shards) {
        Map<Short, JdbcClient> clients = new LinkedHashMap<>();

        // Create a client for each of the connection pools
        shards.forEach((number, dataSource) -> clients.put(number, JdbcClient.create(dataSource)));

        return clients;
    }

    @Bean
    Map<Short, PlatformTransactionManager> bookingDBTransactionManagers(@Qualifier("bookingDBDataSources") Map<Short, DataSource> shards) {
        Map<Short, PlatformTransactionManager> managers = new LinkedHashMap<>();

        // Create a transaction manager for each of the connection pools
        shards.forEach((number, dataSource) -> managers.put(number, new DataSourceTransactionManager(dataSource)));

        return managers;
    }

    // ---------- Helpers ----------
    private HikariDataSource createHikariPool(String url, DatabaseProperties dbProps, String poolName) {
        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(url);
        ds.setUsername(dbProps.username());
        ds.setPassword(dbProps.password());
        ds.setPoolName(poolName);
        ds.setMaximumPoolSize(dbProps.pool().maxSize());
        ds.setMinimumIdle(dbProps.pool().minIdle());
        ds.setConnectionTimeout(dbProps.pool().connectionTimeoutMs());
        return ds;
    }

    private void migrate(DataSource dataSource, String location) {
        Flyway.configure()
                .dataSource(dataSource)
                .locations(location)
                .load()
                .migrate();
    }
}
