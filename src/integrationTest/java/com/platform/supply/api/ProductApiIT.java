package com.platform.supply.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.platform.supply.support.IntegrationTest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

class ProductApiIT extends IntegrationTest {

    private static final String PRODUCT_CHANGED = "ProductChanged";

    @Test
    void createProduct_shouldReturnCreatedProduct_whenValid() {
        var result = post(newProduct("SKU-1001"), "/products");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        var product = body(result);
        assertThat(product.path("externalId").asString()).isEqualTo("SKU-1001");
        assertThat(product.path("categoryId").asString()).isEqualTo(categoryId.toString());
        assertThat(product.path("units"))
                .singleElement()
                .satisfies(unit -> assertThat(unit.path("name").asString()).isEqualTo("bottle"));
    }

    @Test
    void createProduct_shouldWriteProductChangedWithCreatedVersion_whenValid() {
        var product = body(post(newProduct("SKU-1002"), "/products"));

        assertThat(productChangedPayloads())
                .singleElement()
                .satisfies(payload -> {
                    assertThat(payload.path("productId").asString()).isEqualTo(product.path("id").asString());
                    assertThat(payload.path("productVersion").asLong()).isEqualTo(product.path("version").asLong());
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"externalId", "categoryId", "name", "baseUnitName"})
    void createProduct_shouldReturn400AndStoreNothing_whenRequiredFieldMissing(String field) {
        var request = new HashMap<>(newProduct("SKU-1003"));
        request.remove(field);

        var result = post(request, "/products");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(database.countRows("product")).isZero();
    }

    @Test
    void createProduct_shouldReturn404AndStoreNothing_whenCategoryMissing() {
        var request = new HashMap<>(newProduct("SKU-1004"));
        request.put("categoryId", UUID.randomUUID());

        var result = post(request, "/products");

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(database.countRows("product")).isZero();
        assertThat(database.outboxRows()).isEmpty();
    }

    @Test
    void createProduct_shouldReturn409AndWriteNoEvent_whenExternalIdTaken() {
        createProduct("SKU-1005");

        var result = post(newProduct("SKU-1005"), "/products");

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(productChangedPayloads()).hasSize(1);
    }

    @Test
    void getProduct_shouldReturnProduct_whenExists() {
        var productId = createProduct("SKU-2001");

        var result = get("/products/{id}", productId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result).path("externalId").asString()).isEqualTo("SKU-2001");
    }

    @Test
    void getProduct_shouldReturn404ProblemJson_whenProductMissing() {
        var result = get("/products/{id}", UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    }

    @Test
    void listProducts_shouldReturnAllProducts_whenProductsExist() {
        createProduct("SKU-2002");
        createProduct("SKU-2003");

        var products = body(get("/products"));

        assertThat(products.valueStream().map(product -> product.path("externalId").asString()))
                .containsExactlyInAnyOrder("SKU-2002", "SKU-2003");
    }

    @Test
    void updateProduct_shouldMoveProductAndBumpVersionByOne_whenCategoryDiffers() {
        var created = body(post(newProduct("SKU-3001"), "/products"));
        var otherCategoryId = database.insertCategory("CAT-OTHER");

        var result = patch(Map.of("categoryId", otherCategoryId), "/products/{id}", created.path("id").asString());

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result).path("categoryId").asString()).isEqualTo(otherCategoryId.toString());
        assertThat(body(result).path("version").asLong()).isEqualTo(created.path("version").asLong() + 1);
    }

    @Test
    void updateProduct_shouldKeepVersionAndWriteNoEvent_whenCategoryUnchanged() {
        var created = body(post(newProduct("SKU-3002"), "/products"));

        var result = patch(Map.of("categoryId", categoryId), "/products/{id}", created.path("id").asString());

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result).path("version").asLong()).isEqualTo(created.path("version").asLong());
        assertThat(productChangedPayloads()).hasSize(1);
    }

    @Test
    void updateProduct_shouldReturn400_whenBodyEmpty() {
        var productId = createProduct("SKU-3003");

        var result = patch(Map.of(), "/products/{id}", productId);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void updateProduct_shouldReturn404_whenProductMissing() {
        var result = patch(Map.of("categoryId", categoryId), "/products/{id}", UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void updateProduct_shouldReturn404AndChangeNothing_whenCategoryMissing() {
        var productId = createProduct("SKU-3004");

        var result = patch(Map.of("categoryId", UUID.randomUUID()), "/products/{id}", productId);

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(body(get("/products/{id}", productId)).path("categoryId").asString())
                .isEqualTo(categoryId.toString());
        assertThat(productChangedPayloads()).hasSize(1);
    }

    @Test
    void createProductUnit_shouldReturnNonBaseUnit_whenNameFree() {
        var productId = createProduct("SKU-4001");

        var result = post(unit("box", "12"), "/products/{id}/units", productId);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        var unit = body(result);
        assertThat(unit.path("name").asString()).isEqualTo("box");
        assertThat(unit.path("coefficient").asString()).isEqualTo("12");
        assertThat(unit.path("base").asBoolean()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.000", "-1", "1.2345", "1234567890", "1e3", "abc", ""})
    void createProductUnit_shouldReturn400_whenCoefficientIsNotPositiveMeasure(String coefficient) {
        var productId = createProduct("SKU-4002");

        var result = post(unit("box", coefficient), "/products/{id}/units", productId);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void createProductUnit_shouldReturn404_whenProductMissing() {
        var result = post(unit("box", "12"), "/products/{id}/units", UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void createProductUnit_shouldReturn409_whenNameTaken() {
        var productId = createProduct("SKU-4003");

        var result = post(unit("bottle", "6"), "/products/{id}/units", productId);

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void updateProductUnit_shouldReplaceNameAndCoefficient_whenUnitExists() {
        var productId = createProduct("SKU-5001");
        var unitId = createUnit(productId, "box", "12");

        var result = put(unit("crate", "24"), "/products/{id}/units/{unitId}", productId, unitId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result).path("name").asString()).isEqualTo("crate");
        assertThat(body(result).path("coefficient").asString()).isEqualTo("24");
    }

    @Test
    void updateProductUnit_shouldReturn404_whenUnitMissing() {
        var productId = createProduct("SKU-5002");

        var result = put(unit("box", "12"), "/products/{id}/units/{unitId}", productId, UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void updateProductUnit_shouldReturn409_whenBaseCoefficientChanged() {
        var productId = createProduct("SKU-5003");

        var result = put(unit("bottle", "2"), "/products/{id}/units/{unitId}", productId, baseUnitId(productId));

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void deleteProductUnit_shouldRemoveUnit_whenUnitNotBase() {
        var productId = createProduct("SKU-6001");
        var unitId = createUnit(productId, "box", "12");

        var result = delete("/products/{id}/units/{unitId}", productId, unitId);

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(body(get("/products/{id}", productId)).path("units")).hasSize(1);
    }

    @Test
    void deleteProductUnit_shouldReturn404_whenUnitMissing() {
        var productId = createProduct("SKU-6002");

        var result = delete("/products/{id}/units/{unitId}", productId, UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void deleteProductUnit_shouldReturn409_whenUnitIsBase() {
        var productId = createProduct("SKU-6003");

        var result = delete("/products/{id}/units/{unitId}", productId, baseUnitId(productId));

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void setProductPrice_shouldReturnMoneyFormattedPrice_whenPriceTypeExists() {
        var productId = createProduct("SKU-7001");
        var priceTypeId = database.insertPriceType("PT-RETAIL");

        var result = put(Map.of("price", "850.5"), "/products/{id}/prices/{priceTypeId}", productId, priceTypeId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result).path("priceTypeId").asString()).isEqualTo(priceTypeId.toString());
        assertThat(body(result).path("price").asString()).isEqualTo("850.50");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1.00", "1.234", "12345678901", "1e3", "abc", ""})
    void setProductPrice_shouldReturn400_whenPriceIsNotMoney(String price) {
        var productId = createProduct("SKU-7002");
        var priceTypeId = database.insertPriceType("PT-RETAIL");

        var result = put(Map.of("price", price), "/products/{id}/prices/{priceTypeId}", productId, priceTypeId);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void setProductPrice_shouldReturn404_whenPriceTypeMissing() {
        var productId = createProduct("SKU-7003");

        var result = put(Map.of("price", "850.00"), "/products/{id}/prices/{priceTypeId}", productId,
                UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void setPrice_shouldPublishDefaultPriceTypeFlag_whenPriceTypeIsDefault() {
        var productId = createProduct("SKU-7004");
        var defaultPriceTypeId = database.insertPriceType("PT-DEFAULT", true);
        var otherPriceTypeId = database.insertPriceType("PT-RETAIL");

        put(Map.of("price", "900.00"), "/products/{id}/prices/{priceTypeId}", productId, otherPriceTypeId);
        put(Map.of("price", "850.00"), "/products/{id}/prices/{priceTypeId}", productId, defaultPriceTypeId);

        var prices = productChangedPayloads().getLast().path("prices");
        assertThat(prices.valueStream())
                .extracting(price -> price.path("priceTypeId").asString(),
                        price -> price.path("defaultPriceType").asBoolean())
                .containsExactlyInAnyOrder(
                        tuple(defaultPriceTypeId.toString(), true),
                        tuple(otherPriceTypeId.toString(), false));
    }

    @Test
    void productChanges_shouldPublishIncreasingProductVersionAndCurrentCategory_whenProductChanges() {
        var productId = createProduct("SKU-8001");
        var priceTypeId = database.insertPriceType("PT-RETAIL");
        var otherCategoryId = database.insertCategory("CAT-OTHER");

        var unitId = createUnit(productId, "box", "12");
        put(unit("box", "10"), "/products/{id}/units/{unitId}", productId, unitId);
        put(Map.of("price", "850.00"), "/products/{id}/prices/{priceTypeId}", productId, priceTypeId);
        put(Map.of("price", "900.00"), "/products/{id}/prices/{priceTypeId}", productId, priceTypeId);
        delete("/products/{id}/units/{unitId}", productId, unitId);
        patch(Map.of("categoryId", otherCategoryId), "/products/{id}", productId);

        var payloads = productChangedPayloads();
        assertThat(payloads)
                .map(payload -> payload.path("productVersion").asLong())
                .hasSize(7)
                .isSorted()
                .doesNotHaveDuplicates()
                .last()
                .isEqualTo(database.productVersion(UUID.fromString(productId)));
        assertThat(payloads.getLast().path("categoryId").asString()).isEqualTo(otherCategoryId.toString());
        assertThat(payloads.getLast().path("categoryName").asString()).isEqualTo("Category CAT-OTHER");
    }

    private String createProduct(String externalId) {
        var result = post(newProduct(externalId), "/products");
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return body(result)
                .path("id")
                .asString();
    }

    private String createUnit(String productId, String name, String coefficient) {
        return body(post(unit(name, coefficient), "/products/{id}/units", productId))
                .path("id")
                .asString();
    }

    private String baseUnitId(String productId) {
        return body(get("/products/{id}", productId))
                .path("units")
                .valueStream()
                .filter(unit -> unit.path("base").asBoolean())
                .findFirst()
                .map(unit -> unit.path("id").asString())
                .orElseThrow();
    }

    private List<JsonNode> productChangedPayloads() {
        return database.outboxRows(PRODUCT_CHANGED)
                .stream()
                .map(row -> json(row.payload()).path("payload"))
                .toList();
    }

    private Map<String, Object> newProduct(String externalId) {
        return Map.of("externalId", externalId, "categoryId", categoryId, "name", "Sunflower oil 1 L",
                "baseUnitName", "bottle");
    }

    private static Map<String, Object> unit(String name, String coefficient) {
        return Map.of("name", name, "coefficient", coefficient);
    }
}
