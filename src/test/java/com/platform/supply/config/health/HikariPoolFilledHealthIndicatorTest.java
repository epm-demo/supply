package com.platform.supply.config.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Status;

class HikariPoolFilledHealthIndicatorTest {

    private static final int MINIMUM_IDLE = 13;

    private final DataSource dataSource = mock(DataSource.class);
    private final HikariDataSource hikari = mock(HikariDataSource.class);
    private final HikariPoolMXBean pool = mock(HikariPoolMXBean.class);

    @BeforeEach
    void unwrapToHikari() throws SQLException {
        when(dataSource.unwrap(HikariDataSource.class)).thenReturn(hikari);
        when(hikari.getMinimumIdle()).thenReturn(MINIMUM_IDLE);
    }

    @Test
    void health_shouldBeDown_whenTotalConnectionsBelowMinimumIdle() {
        poolHolds(MINIMUM_IDLE - 1);

        var health = new HikariPoolFilledHealthIndicator(dataSource).health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("totalConnections", MINIMUM_IDLE - 1);
    }

    @Test
    void health_shouldBeUp_whenTotalConnectionsReachMinimumIdle() {
        poolHolds(MINIMUM_IDLE);

        var health = new HikariPoolFilledHealthIndicator(dataSource).health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
        assertThat(health.getDetails()).containsEntry("minimumIdle", MINIMUM_IDLE);
    }

    @Test
    void health_shouldBeUp_whenTotalConnectionsExceedMinimumIdle() {
        poolHolds(MINIMUM_IDLE + 2);

        var health = new HikariPoolFilledHealthIndicator(dataSource).health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
    }

    @Test
    void health_shouldBeDown_whenPoolNotStarted() {
        when(hikari.getHikariPoolMXBean()).thenReturn(null);

        var health = new HikariPoolFilledHealthIndicator(dataSource).health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("totalConnections", 0);
    }

    @Test
    void constructor_shouldThrow_whenDataSourceIsNotHikari() throws SQLException {
        when(dataSource.unwrap(HikariDataSource.class)).thenThrow(new SQLException("not a wrapper"));

        assertThatThrownBy(() -> new HikariPoolFilledHealthIndicator(dataSource))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Hikari");
    }

    private void poolHolds(int totalConnections) {
        when(hikari.getHikariPoolMXBean()).thenReturn(pool);
        when(pool.getTotalConnections()).thenReturn(totalConnections);
    }
}
