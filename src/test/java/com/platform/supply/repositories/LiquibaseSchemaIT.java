package com.platform.supply.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class LiquibaseSchemaIT extends IntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void liquibase_shouldCreateAllTables_whenContextStarts() {
        var tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'", String.class);

        assertThat(tables).contains(
                "product", "product_unit", "price_type", "product_price", "client",
                "purchase_order", "order_line", "outbox", "databasechangelog");
    }

    @Test
    void liquibase_shouldCreatePartialIndexForUnsentOutboxRows_whenContextStarts() {
        var indexDefinition = jdbcTemplate.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE indexname = 'ix_outbox_unsent'", String.class);

        assertThat(indexDefinition)
                .contains("sent_at IS NULL")
                .contains("failed_at IS NULL");
    }
}
