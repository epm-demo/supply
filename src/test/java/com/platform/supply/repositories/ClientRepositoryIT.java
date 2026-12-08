package com.platform.supply.repositories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.platform.supply.entities.client.Client;
import com.platform.supply.repositories.ClientRepository;
import com.platform.supply.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

class ClientRepositoryIT extends IntegrationTest {

    private static final String EMAIL = "shared@example.com";

    @Autowired
    private ClientRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID priceTypeId;

    @BeforeEach
    void seedPriceType() {
        priceTypeId = database.insertPriceType("PT-REPO");
    }

    @Test
    void save_shouldRejectDuplicateEmail_whenServiceCheckBypassed() {
        repository.saveAndFlush(new Client("CL-R1", "First", EMAIL, "1 Street", priceTypeId));

        assertThatThrownBy(() -> repository.saveAndFlush(new Client("CL-R2", "Second", EMAIL, "2 Street", priceTypeId)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(database.countRows("client")).isEqualTo(1);
    }

    @Test
    void save_shouldRejectNullEmail_whenEmailMissing() {
        assertThatThrownBy(() -> repository.saveAndFlush(new Client("CL-R3", "Nameless", null, "1 Street", priceTypeId)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(database.countRows("client")).isZero();
    }

    @Test
    void insert_shouldRejectNullEmail_whenInsertedWithPlainSql() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO client (id, external_id, name, email, address, price_type_id) VALUES (?, ?, ?, NULL, ?, ?)",
                UUID.randomUUID(), "CL-R4", "Nameless", "1 Street", priceTypeId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void insert_shouldRejectDuplicateEmail_whenInsertedWithPlainSql() {
        database.insertClient("CL-R5", priceTypeId);

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO client (id, external_id, name, email, address, price_type_id) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), "CL-R6", "Other", "cl-r5@example.com", "1 Street", priceTypeId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void existsByEmail_shouldReturnTrue_whenEmailStored() {
        database.insertClient("CL-R7", priceTypeId);

        assertThat(repository.existsByEmail("cl-r7@example.com")).isTrue();
        assertThat(repository.existsByEmail("other@example.com")).isFalse();
    }
}
