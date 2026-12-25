package shrinejar.roomscanner_accountservice.account.config;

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

    // ---------- Account shards ----------
    @Bean
    Map<Short, DataSource> accountDBDataSources(DatabaseProperties dbProps) {
        Map<Short, DataSource> shards = new LinkedHashMap<>();

        // Create a connection pool for each shard and apply the starter schema if needed
        for (short i = 0; i < dbProps.shardUrls().size(); i++) {
            HikariDataSource pool = createHikariPool(dbProps.shardUrls().get(i), dbProps, "shard-" + i + "-pool");
            migrate(pool, "classpath:db/migration/account_shards");
            shards.put(i, pool);
        }

        return shards;
    }

    @Bean
    Map<Short, JdbcClient> accountDBClients(@Qualifier("accountDBDataSources") Map<Short, DataSource> shards) {
        Map<Short, JdbcClient> clients = new LinkedHashMap<>();

        // Create a client for each of the connection pools
        shards.forEach((number, dataSource) -> clients.put(number, JdbcClient.create(dataSource)));

        return clients;
    }

    @Bean
    Map<Short, PlatformTransactionManager> accountDBTransactionManagers(@Qualifier("accountDBDataSources") Map<Short, DataSource> shards) {
        Map<Short, PlatformTransactionManager> managers = new LinkedHashMap<>();

        // Create a transaction manager for each of the connection pools
        shards.forEach((number, dataSource) -> managers.put(number, new DataSourceTransactionManager(dataSource)));

        return managers;
    }

    // ---------- Account directory ----------
    @Bean
    DataSource directoryDBDataSource(DatabaseProperties dbProps) {
        // Create a connection pool for the account directory and apply the starter schema if needed
        HikariDataSource pool = createHikariPool(dbProps.directoryUrl(), dbProps, "directory-pool");
        migrate(pool, "classpath:db/migration/account_directory");
        return pool;
    }

    @Bean
    JdbcClient directoryDBClient(@Qualifier("directoryDBDataSource") DataSource dataSource) {
        // Create a client for the account directory db connection pool
        return JdbcClient.create(dataSource);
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