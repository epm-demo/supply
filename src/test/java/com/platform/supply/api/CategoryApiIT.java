package com.platform.supply.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.platform.supply.support.IntegrationTest;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

class CategoryApiIT extends IntegrationTest {

    @Test
    void createCategory_shouldReturnTopLevelCategory_whenParentOmitted() {
        var result = post(newCategory("CAT-1", "Oils and fats"), "/categories");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        var category = body(result);
        assertThat(UUID.fromString(category.path("id").asString())).isNotNull();
        assertThat(category.path("externalId").asString()).isEqualTo("CAT-1");
        assertThat(category.path("name").asString()).isEqualTo("Oils and fats");
        assertThat(category.has("parentId")).isTrue();
        assertThat(category.path("parentId").isNull()).isTrue();
    }

    @Test
    void createCategory_shouldReturnChildCategory_whenParentIdGiven() {
        var parentId = createCategory("CAT-2", "Groceries", null);

        var result = post(newCategory("CAT-3", "Oils", parentId), "/categories");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(body(result).path("parentId").asString()).isEqualTo(parentId);
    }

    @Test
    void createCategory_shouldReturn400_whenNameMissing() {
        var request = new HashMap<>(newCategory("CAT-4", "Oils"));
        request.remove("name");

        var result = post(request, "/categories");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(database.countRows("category")).isEqualTo(1);
        assertThat(database.outboxRows()).isEmpty();
    }

    @Test
    void createCategory_shouldReturn400_whenExternalIdMissing() {
        var request = new HashMap<>(newCategory("CAT-5", "Oils"));
        request.remove("externalId");

        var result = post(request, "/categories");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(database.countRows("category")).isEqualTo(1);
        assertThat(database.outboxRows()).isEmpty();
    }

    @Test
    void createCategory_shouldReturn404_whenParentMissing() {
        var result = post(newCategory("CAT-6", "Oils", UUID.randomUUID().toString()), "/categories");

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    }

    @Test
    void createCategory_shouldStoreNothingAndWriteNoEvent_whenParentMissing() {
        post(newCategory("CAT-7", "Oils", UUID.randomUUID().toString()), "/categories");

        assertThat(database.countRows("category")).isEqualTo(1);
        assertThat(database.outboxRows()).isEmpty();
    }

    @Test
    void createCategory_shouldReturn409_whenExternalIdTaken() {
        post(newCategory("CAT-8", "Oils"), "/categories");

        var result = post(newCategory("CAT-8", "Other name"), "/categories");

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    }

    @Test
    void createCategory_shouldStoreNoSecondCategory_whenExternalIdTaken() {
        post(newCategory("CAT-9", "Oils"), "/categories");

        post(newCategory("CAT-9", "Other name"), "/categories");

        assertThat(database.countRows("category")).isEqualTo(2);
    }

    @Test
    void createCategory_shouldReturn401_whenTokenMissing() {
        var result = mvc.post()
                .uri("/categories")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(newCategory("CAT-10", "Oils")))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(database.outboxRows()).isEmpty();
    }

    @Test
    void listCategories_shouldReturn401_whenTokenMissing() {
        var result = mvc.get()
                .uri("/categories")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void createCategory_shouldWriteNoOutboxRow_whenCategoriesCreated() {
        var parentId = createCategory("CAT-11", "Groceries", null);
        createCategory("CAT-12", "Oils", parentId);

        assertThat(database.outboxRows()).isEmpty();
    }

    @Test
    void listCategories_shouldReturnFlatListWithParentIds_whenCategoriesNestThreeLevels() {
        var rootId = createCategory("CAT-14", "Groceries", null);
        var middleId = createCategory("CAT-15", "Oils", rootId);
        var leafId = createCategory("CAT-16", "Sunflower oils", middleId);

        var categories = body(get("/categories"));

        assertThat(categories.isArray()).isTrue();
        assertThat(categories.valueStream()
                .map(category -> tuple(category.path("id").asString(), category.path("parentId").asString(null))))
                .contains(tuple(rootId, null), tuple(middleId, rootId), tuple(leafId, middleId));
    }

    @Test
    void listCategories_shouldReturnExternalIdAndName_whenCategoriesExist() {
        createCategory("CAT-17", "Groceries", null);

        var categories = body(get("/categories"));

        assertThat(categories.valueStream()
                .map(category -> tuple(category.path("externalId").asString(), category.path("name").asString())))
                .contains(tuple("CAT-17", "Groceries"));
    }

    private String createCategory(String externalId, String name, String parentId) {
        var result = post(newCategory(externalId, name, parentId), "/categories");
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return body(result)
                .path("id")
                .asString();
    }

    private static Map<String, Object> newCategory(String externalId, String name) {
        return Map.of("externalId", externalId, "name", name);
    }

    private static Map<String, Object> newCategory(String externalId, String name, String parentId) {
        if (parentId == null) {
            return newCategory(externalId, name);
        }
        return Map.of("externalId", externalId, "name", name, "parentId", parentId);
    }
}
