package shrinejar.roomscanner_catalogueservice.shared.config;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import com.zaxxer.hikari.HikariDataSource;

/**
 * One connection pool for the Catalogue DB, migrated with Flyway on start-up.
 * Every repository asks for the "catalogueDBClient" bean, so switching to shards later
 * only changes this class and the repositories, not the services or controllers.
 */
@Configuration
@EnableTransactionManagement
@EnableConfigurationProperties(DatabaseProperties.class)
class DatabaseConfigs {

    @Bean
    DataSource catalogueDBDataSource(DatabaseProperties dbProps) {
        HikariDataSource pool = new HikariDataSource();
        pool.setJdbcUrl(dbProps.url());
        pool.setUsername(dbProps.username());
        pool.setPassword(dbProps.password());
        pool.setPoolName("catalogue-pool");
        pool.setMaximumPoolSize(dbProps.pool().maxSize());
        pool.setMinimumIdle(dbProps.pool().minIdle());
        pool.setConnectionTimeout(dbProps.pool().connectionTimeoutMs());

        Flyway.configure()
                .dataSource(pool)
                .locations("classpath:db/migration/catalogue")
                .load()
                .migrate();

        return pool;
    }

    @Bean
    JdbcClient catalogueDBClient(@Qualifier("catalogueDBDataSource") DataSource dataSource) {
        return JdbcClient.create(dataSource);
    }

    // Lets @Transactional service methods write a change and its outbox event together
    @Bean
    PlatformTransactionManager transactionManager(@Qualifier("catalogueDBDataSource") DataSource dataSource) {
        return new JdbcTransactionManager(dataSource);
    }
}
