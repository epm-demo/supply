package com.platform.supply.config.health;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.sql.SQLException;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

@Component
class HikariPoolFilledHealthIndicator implements HealthIndicator {

    private final HikariDataSource hikari;

    HikariPoolFilledHealthIndicator(DataSource dataSource) {
        this.hikari = unwrapHikari(dataSource);
    }

    @Override
    public Health health() {
        var minimumIdle = hikari.getMinimumIdle();
        var totalConnections = totalConnections();
        var builder = totalConnections >= minimumIdle ? Health.up() : Health.down();
        return builder.withDetail("totalConnections", totalConnections)
                .withDetail("minimumIdle", minimumIdle)
                .build();
    }

    private int totalConnections() {
        return Optional.ofNullable(hikari.getHikariPoolMXBean())
                .map(HikariPoolMXBean::getTotalConnections)
                .orElse(0);
    }

    private static HikariDataSource unwrapHikari(DataSource dataSource) {
        try {
            return dataSource.unwrap(HikariDataSource.class);
        } catch (SQLException e) {
            throw new IllegalStateException("The application data source is not a Hikari pool", e);
        }
    }
}
