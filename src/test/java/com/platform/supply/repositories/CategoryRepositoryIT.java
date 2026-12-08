package com.platform.supply.repositories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.platform.supply.entities.category.Category;
import com.platform.supply.support.IntegrationTest;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

class CategoryRepositoryIT extends IntegrationTest {

    private static final String INSERT_CATEGORY = "INSERT INTO category (id, external_id, name, parent_id) VALUES (?, ?, ?, ?)";

    @Autowired
    private CategoryRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void save_shouldRejectDuplicateExternalId_whenServiceCheckBypassed() {
        repository.saveAndFlush(new Category("CAT-R1", "First", Optional.empty()));

        assertThatThrownBy(() -> repository.saveAndFlush(new Category("CAT-R1", "Second", Optional.empty())))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(database.countRows("category")).isEqualTo(2);
    }

    @Test
    void insert_shouldRejectDuplicateExternalId_whenInsertedWithPlainSql() {
        database.insertCategory("CAT-R2");

        assertThatThrownBy(() -> jdbc.update(INSERT_CATEGORY, UUID.randomUUID(), "CAT-R2", "Other", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void insert_shouldRejectUnknownParent_whenParentIdMatchesNoCategory() {
        assertThatThrownBy(() -> jdbc.update(INSERT_CATEGORY, UUID.randomUUID(), "CAT-R3", "Orphan", UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void save_shouldRejectUnknownParent_whenServiceCheckBypassed() {
        var orphan = new Category("CAT-R4", "Orphan", Optional.of(UUID.randomUUID()));

        assertThatThrownBy(() -> repository.saveAndFlush(orphan))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void insert_shouldAcceptNullParent_whenCategoryTopLevel() {
        var inserted = jdbc.update(INSERT_CATEGORY, UUID.randomUUID(), "CAT-R5", "Top", null);

        assertThat(inserted).isEqualTo(1);
    }

    @Test
    void save_shouldPersistParentId_whenParentExists() {
        var parentId = database.insertCategory("CAT-R6");

        var saved = repository.saveAndFlush(new Category("CAT-R7", "Child", Optional.of(parentId)));

        assertThat(repository.findById(saved.getId()))
                .get()
                .extracting(category -> category.getParentId().orElseThrow())
                .isEqualTo(parentId);
    }

    @Test
    void existsByExternalId_shouldReturnTrueOnlyForStoredExternalId_whenCategoryStored() {
        database.insertCategory("CAT-R8");

        assertThat(repository.existsByExternalId("CAT-R8")).isTrue();
        assertThat(repository.existsByExternalId("CAT-R9")).isFalse();
    }
}
