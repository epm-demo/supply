package com.platform.supply.repositories;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.platform.supply.entities.product.Product;
import com.platform.supply.support.IntegrationTest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

class ProductCategoryRepositoryIT extends IntegrationTest {

    private static final String INSERT_PRODUCT = """
            INSERT INTO product (id, external_id, category_id, name, active, version, created_at, updated_at)
            VALUES (?, ?, ?, 'Product', true, 0, ?, ?)
            """;

    @Autowired
    private ProductRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void insert_shouldRejectNullCategory_whenInsertedWithPlainSql() {
        assertThatThrownBy(() -> insertProduct("SKU-R1", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void insert_shouldRejectUnknownCategory_whenCategoryIdMatchesNoCategory() {
        assertThatThrownBy(() -> insertProduct("SKU-R2", UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void save_shouldRejectNullCategory_whenCategoryMissing() {
        var product = new Product("SKU-R3", null, "Product", true, "piece");

        assertThatThrownBy(() -> repository.saveAndFlush(product))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void save_shouldRejectUnknownCategory_whenServiceCheckBypassed() {
        var product = new Product("SKU-R4", UUID.randomUUID(), "Product", true, "piece");

        assertThatThrownBy(() -> repository.saveAndFlush(product))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void delete_shouldRejectCategory_whenProductReferencesIt() {
        database.insertProduct("SKU-R5");

        assertThatThrownBy(() -> jdbc.update("DELETE FROM category WHERE external_id = 'CAT-SKU-R5'"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void insertProduct(String externalId, UUID productCategoryId) {
        var now = Timestamp.from(Instant.now());
        jdbc.update(INSERT_PRODUCT, UUID.randomUUID(), externalId, productCategoryId, now, now);
    }
}
