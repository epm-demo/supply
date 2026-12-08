package com.platform.supply.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.platform.supply.support.IntegrationTest;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

class CategoryApiIT extends IntegrationTest {

    private static final int DEFAULT_CATEGORY_COUNT = 1;

    @Test
    void createCategory_shouldReturnTopLevelCategory_whenParentOmitted() {
        var result = post(newCategory("CAT-1", "Oils and fats"), "/categories");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        var category = body(result);
        assertThat(category.path("externalId").asString()).isEqualTo("CAT-1");
        assertThat(category.path("name").asString()).isEqualTo("Oils and fats");
        assertThat(category.has("parentId")).isTrue();
        assertThat(category.path("parentId").isNull()).isTrue();
    }

    @Test
    void createCategory_shouldReturnChildCategory_whenParentExists() {
        var parentId = createCategory(newCategory("CAT-2", "Groceries"));

        var result = post(newCategory("CAT-3", "Oils", parentId), "/categories");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(body(result).path("parentId").asString()).isEqualTo(parentId);
    }

    @Test
    void createCategory_shouldWriteNoEvent_whenCategoryCreated() {
        createCategory(newCategory("CAT-4", "Groceries"));

        assertThat(database.outboxRows()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"externalId", "name"})
    void createCategory_shouldReturn400AndStoreNothing_whenRequiredFieldMissing(String field) {
        var request = new HashMap<>(newCategory("CAT-5", "Oils"));
        request.remove(field);

        var result = post(request, "/categories");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(database.countRows("category")).isEqualTo(DEFAULT_CATEGORY_COUNT);
    }

    @Test
    void createCategory_shouldReturn404AndStoreNothing_whenParentMissing() {
        var result = post(newCategory("CAT-6", "Oils", UUID.randomUUID().toString()), "/categories");

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(database.countRows("category")).isEqualTo(DEFAULT_CATEGORY_COUNT);
    }

    @Test
    void createCategory_shouldReturn409AndStoreNothing_whenExternalIdTaken() {
        createCategory(newCategory("CAT-7", "Oils"));

        var result = post(newCategory("CAT-7", "Other name"), "/categories");

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(database.countRows("category")).isEqualTo(DEFAULT_CATEGORY_COUNT + 1);
    }

    @Test
    void listCategories_shouldReturnFlatListWithParentIds_whenCategoriesNest() {
        var rootId = createCategory(newCategory("CAT-8", "Groceries"));
        var middleId = createCategory(newCategory("CAT-9", "Oils", rootId));
        var leafId = createCategory(newCategory("CAT-10", "Sunflower oils", middleId));

        var categories = body(get("/categories"));

        assertThat(categories.valueStream()
                .map(category -> tuple(category.path("id").asString(), category.path("parentId").asString(null))))
                .contains(tuple(rootId, null), tuple(middleId, rootId), tuple(leafId, middleId));
    }

    private String createCategory(Map<String, Object> request) {
        var result = post(request, "/categories");
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return body(result)
                .path("id")
                .asString();
    }

    private static Map<String, Object> newCategory(String externalId, String name) {
        return Map.of("externalId", externalId, "name", name);
    }

    private static Map<String, Object> newCategory(String externalId, String name, String parentId) {
        return Map.of("externalId", externalId, "name", name, "parentId", parentId);
    }
}
