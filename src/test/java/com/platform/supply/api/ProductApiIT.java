package com.platform.supply.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jwt.JWTClaimsSet;
import com.platform.supply.support.IntegrationTest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

class ProductApiIT extends IntegrationTest {

    private static final String PRODUCT_CHANGED = "ProductChanged";

    @Test
    void createProduct_shouldWriteProductChangedToOutbox_whenValid() {
        var product = body(post(newProduct("SKU-1001"), "/products"));

        var outbox = database.outboxRows(PRODUCT_CHANGED);

        assertThat(outbox)
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.aggregateId()).hasToString(product.path("id").asString());
                    var envelope = json(row.payload());
                    assertEnvelope(envelope, PRODUCT_CHANGED);
                    var payload = envelope.path("payload");
                    assertThat(payload.path("productId").asString()).isEqualTo(product.path("id").asString());
                    assertThat(payload.path("externalId").asString()).isEqualTo("SKU-1001");
                    assertThat(payload.path("name").asString()).isEqualTo("Sunflower oil 1 L");
                    assertThat(payload.path("active").asBoolean()).isTrue();
                    assertThat(payload.path("productVersion").asLong()).isEqualTo(product.path("version").asLong());
                    assertThat(payload.path("units"))
                            .singleElement()
                            .satisfies(unit -> {
                                assertThat(unit.path("unitId").asString())
                                        .isEqualTo(product.path("units").get(0).path("id").asString());
                                assertThat(unit.path("name").asString()).isEqualTo("bottle");
                                assertThat(unit.path("coefficient").asString()).isEqualTo("1");
                                assertThat(unit.path("base").asBoolean()).isTrue();
                            });
                    assertThat(payload.path("prices").isEmpty()).isTrue();
                });
    }

    @Test
    void createProduct_shouldReturnCreatedProductWithBaseUnit_whenValid() {
        var result = post(newProduct("SKU-1002"), "/products");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        var product = body(result);
        assertThat(product.path("externalId").asString()).isEqualTo("SKU-1002");
        assertThat(product.path("active").asBoolean()).isTrue();
        assertThat(product.path("units"))
                .singleElement()
                .satisfies(unit -> assertThat(unit.path("base").asBoolean()).isTrue());
    }

    @Test
    void createProduct_shouldReturn409_whenExternalIdTaken() {
        post(newProduct("SKU-1003"), "/products");

        var result = post(newProduct("SKU-1003"), "/products");

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void createProduct_shouldReturn400_whenBaseUnitNameMissing() {
        var result = post(Map.of("externalId", "SKU-1004", "name", "Sunflower oil 1 L"), "/products");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void createProduct_shouldNotWriteOutbox_whenExternalIdTaken() {
        post(newProduct("SKU-1005"), "/products");

        post(newProduct("SKU-1005"), "/products");

        assertThat(database.outboxRows()).hasSize(1);
    }

    @Test
    void createProduct_shouldReturn401_whenTokenMissing() {
        var result = mvc.post()
                .uri("/products")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(newProduct("SKU-1006")))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void createProduct_shouldReturn401_whenClientIdNotAllowed() {
        var result = postWithToken(claims -> claims.claim("client_id", "unknown-client"));

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void createProduct_shouldReturn401_whenTokenIsIdToken() {
        var result = postWithToken(claims -> claims.claim("token_use", "id"));

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void createProduct_shouldReturn401_whenIssuerDiffers() {
        var result = postWithToken(claims -> claims.issuer("http://localhost/other-pool"));

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void updateProduct_shouldWriteProductChangedToOutbox_whenValid() {
        var productId = createProduct("SKU-2001");

        var updated = body(patch(Map.of("active", false), "/products/{id}", productId));

        var events = productChangedPayloads();
        assertThat(events).hasSize(2);
        var latest = events.getLast();
        assertThat(latest.path("productId").asString()).isEqualTo(productId);
        assertThat(latest.path("active").asBoolean()).isFalse();
        assertThat(latest.path("productVersion").asLong())
                .isGreaterThan(events.getFirst().path("productVersion").asLong())
                .isEqualTo(updated.path("version").asLong());
    }

    @Test
    void updateProduct_shouldNotWriteOutbox_whenActiveUnchanged() {
        var productId = createProduct("SKU-2002");

        var result = patch(Map.of("active", true), "/products/{id}", productId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(productChangedPayloads()).hasSize(1);
    }

    @Test
    void updateProduct_shouldKeepVersion_whenActiveUnchanged() {
        var created = body(post(newProduct("SKU-2003"), "/products"));

        var updated = body(patch(Map.of("active", true), "/products/{id}", created.path("id").asString()));

        assertThat(updated.path("version").asLong()).isEqualTo(created.path("version").asLong());
        assertThat(body(get("/products/{id}", created.path("id").asString())).path("version").asLong())
                .isEqualTo(created.path("version").asLong());
    }

    @Test
    void updateProduct_shouldBumpVersion_whenActiveChanged() {
        var created = body(post(newProduct("SKU-2004"), "/products"));

        var updated = body(patch(Map.of("active", false), "/products/{id}", created.path("id").asString()));

        assertThat(updated.path("version").asLong()).isGreaterThan(created.path("version").asLong());
    }

    @Test
    void updateProduct_shouldReturn404_whenProductMissing() {
        var result = patch(Map.of("active", false), "/products/{id}", UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void getProduct_shouldReturnProduct_whenExists() {
        var productId = createProduct("SKU-3001");

        var result = get("/products/{id}", productId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result).path("externalId").asString()).isEqualTo("SKU-3001");
    }

    @Test
    void getProduct_shouldReturn404_whenProductMissing() {
        var result = get("/products/{id}", UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void listProducts_shouldReturnAllProducts_whenProductsExist() {
        createProduct("SKU-4001");
        createProduct("SKU-4002");

        var products = body(get("/products"));

        assertThat(products.valueStream().map(product -> product.path("externalId").asString()))
                .containsExactlyInAnyOrder("SKU-4001", "SKU-4002");
    }

    @Test
    void createProductUnit_shouldAddNonBaseUnit_whenNameFree() {
        var productId = createProduct("SKU-5001");

        var result = post(unit("box", "12"), "/products/{id}/units", productId);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        var unit = body(result);
        assertThat(unit.path("name").asString()).isEqualTo("box");
        assertThat(unit.path("coefficient").asString()).isEqualTo("12");
        assertThat(unit.path("base").asBoolean()).isFalse();
    }

    @Test
    void createProductUnit_shouldReturn409_whenNameTaken() {
        var productId = createProduct("SKU-5002");

        var result = post(unit("bottle", "6"), "/products/{id}/units", productId);

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void createProductUnit_shouldReturn400_whenCoefficientZero() {
        var productId = createProduct("SKU-5003");

        var result = post(unit("box", "0"), "/products/{id}/units", productId);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void createProductUnit_shouldReturn404_whenProductMissing() {
        var result = post(unit("box", "12"), "/products/{id}/units", UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void updateProductUnit_shouldReplaceNameAndCoefficient_whenUnitExists() {
        var productId = createProduct("SKU-5101");
        var unitId = body(post(unit("box", "12"), "/products/{id}/units", productId))
                .path("id")
                .asString();

        var result = put(unit("crate", "24"), "/products/{id}/units/{unitId}", productId, unitId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result).path("name").asString()).isEqualTo("crate");
        assertThat(body(result).path("coefficient").asString()).isEqualTo("24");
    }

    @Test
    void updateProductUnit_shouldReturn409_whenBaseCoefficientChanged() {
        var productId = createProduct("SKU-5102");

        var result = put(unit("bottle", "2"), "/products/{id}/units/{unitId}", productId, baseUnitId(productId));

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void updateProductUnit_shouldReturn404_whenUnitMissing() {
        var productId = createProduct("SKU-5103");

        var result = put(unit("box", "12"), "/products/{id}/units/{unitId}", productId, UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void deleteProductUnit_shouldRemoveUnit_whenUnitNotBase() {
        var productId = createProduct("SKU-5201");
        var unitId = body(post(unit("box", "12"), "/products/{id}/units", productId))
                .path("id")
                .asString();

        var result = delete("/products/{id}/units/{unitId}", productId, unitId);

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(body(get("/products/{id}", productId)).path("units")).hasSize(1);
    }

    @Test
    void deleteProductUnit_shouldReturn409_whenUnitIsBase() {
        var productId = createProduct("SKU-5202");

        var result = delete("/products/{id}/units/{unitId}", productId, baseUnitId(productId));

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void setProductPrice_shouldStorePrice_whenPriceTypeExists() {
        var productId = createProduct("SKU-6001");
        var priceTypeId = database.insertPriceType("PT-RETAIL");

        var result = put(Map.of("price", "850.5"), "/products/{id}/prices/{priceTypeId}", productId, priceTypeId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result).path("priceTypeId").asString()).isEqualTo(priceTypeId.toString());
        assertThat(body(result).path("price").asString()).isEqualTo("850.50");
    }

    @Test
    void setProductPrice_shouldPublishPriceInProductChanged_whenPriceSet() {
        var productId = createProduct("SKU-6002");
        var priceTypeId = database.insertPriceType("PT-RETAIL");

        put(Map.of("price", "850.00"), "/products/{id}/prices/{priceTypeId}", productId, priceTypeId);

        assertThat(productChangedPayloads().getLast().path("prices"))
                .singleElement()
                .satisfies(price -> {
                    assertThat(price.path("priceTypeId").asString()).isEqualTo(priceTypeId.toString());
                    assertThat(price.path("price").asString()).isEqualTo("850.00");
                });
    }

    @Test
    void setProductPrice_shouldReturn404_whenPriceTypeMissing() {
        var productId = createProduct("SKU-6003");

        var result = put(Map.of("price", "850.00"), "/products/{id}/prices/{priceTypeId}", productId,
                UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void setProductPrice_shouldReturn400_whenPriceNegative() {
        var productId = createProduct("SKU-6004");
        var priceTypeId = database.insertPriceType("PT-RETAIL");

        var result = put(Map.of("price", "-1.00"), "/products/{id}/prices/{priceTypeId}", productId, priceTypeId);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void productChanges_shouldPublishStrictlyIncreasingProductVersion_whenUnitsAndPricesChange() {
        var productId = createProduct("SKU-7001");
        var priceTypeId = database.insertPriceType("PT-RETAIL");

        var unitId = body(post(unit("box", "12"), "/products/{id}/units", productId))
                .path("id")
                .asString();
        put(unit("box", "10"), "/products/{id}/units/{unitId}", productId, unitId);
        put(Map.of("price", "850.00"), "/products/{id}/prices/{priceTypeId}", productId, priceTypeId);
        put(Map.of("price", "900.00"), "/products/{id}/prices/{priceTypeId}", productId, priceTypeId);
        delete("/products/{id}/units/{unitId}", productId, unitId);

        var versions = productChangedPayloads()
                .stream()
                .map(payload -> payload.path("productVersion").asLong())
                .toList();
        assertThat(versions)
                .hasSize(6)
                .isSortedAccordingTo(Long::compare)
                .doesNotHaveDuplicates();
    }

    @Test
    void createProduct_shouldReturn400_whenCategoryIdMissing() {
        var request = new HashMap<>(newProduct("SKU-8001"));
        request.remove("categoryId");

        var result = post(request, "/products");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(database.countRows("product")).isZero();
        assertThat(database.outboxRows()).isEmpty();
    }

    @Test
    void createProduct_shouldReturn404_whenCategoryMissing() {
        var request = new HashMap<>(newProduct("SKU-8002"));
        request.put("categoryId", UUID.randomUUID());

        var result = post(request, "/products");

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(database.countRows("product")).isZero();
        assertThat(database.outboxRows()).isEmpty();
    }

    @Test
    void createProduct_shouldReturnCategoryId_whenValid() {
        var result = post(newProduct("SKU-8003"), "/products");

        assertThat(body(result).path("categoryId").asString()).isEqualTo(categoryId.toString());
    }

    @Test
    void getProduct_shouldReturnCategoryId_whenProductCreated() {
        var productId = createProduct("SKU-8004");

        var result = get("/products/{id}", productId);

        assertThat(body(result).path("categoryId").asString()).isEqualTo(categoryId.toString());
    }

    @Test
    void createProduct_shouldCarryCategoryIdInProductChanged_whenValid() {
        post(newProduct("SKU-8005"), "/products");

        assertThat(productChangedPayloads())
                .singleElement()
                .satisfies(payload -> assertThat(payload.path("categoryId").asString()).isEqualTo(categoryId.toString()));
    }

    @Test
    void updateProduct_shouldChangeCategoryAndBumpVersionByOne_whenCategoryDiffers() {
        var created = body(post(newProduct("SKU-8101"), "/products"));
        var otherCategoryId = database.insertCategory("CAT-OTHER");

        var result = patch(Map.of("categoryId", otherCategoryId), "/products/{id}", created.path("id").asString());

        assertThat(result).hasStatus(HttpStatus.OK);
        var updated = body(result);
        assertThat(updated.path("categoryId").asString()).isEqualTo(otherCategoryId.toString());
        assertThat(updated.path("version").asLong()).isEqualTo(created.path("version").asLong() + 1);
        assertThat(body(get("/products/{id}", created.path("id").asString())).path("categoryId").asString())
                .isEqualTo(otherCategoryId.toString());
    }

    @Test
    void updateProduct_shouldWriteOneProductChangedWithNewCategoryId_whenCategoryDiffers() {
        var created = body(post(newProduct("SKU-8102"), "/products"));
        var otherCategoryId = database.insertCategory("CAT-OTHER");

        var updated = body(patch(Map.of("categoryId", otherCategoryId), "/products/{id}", created.path("id").asString()));

        var events = productChangedPayloads();
        assertThat(events).hasSize(2);
        var latest = events.getLast();
        assertThat(latest.path("productId").asString()).isEqualTo(created.path("id").asString());
        assertThat(latest.path("categoryId").asString()).isEqualTo(otherCategoryId.toString());
        assertThat(latest.path("productVersion").asLong()).isEqualTo(updated.path("version").asLong());
    }

    @Test
    void updateProduct_shouldKeepVersionAndWriteNoEvent_whenCategoryUnchanged() {
        var created = body(post(newProduct("SKU-8103"), "/products"));

        var result = patch(Map.of("categoryId", categoryId), "/products/{id}", created.path("id").asString());

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result).path("version").asLong()).isEqualTo(created.path("version").asLong());
        assertThat(productChangedPayloads()).hasSize(1);
    }

    @Test
    void updateProduct_shouldReturn404_whenCategoryMissing() {
        var created = body(post(newProduct("SKU-8104"), "/products"));

        var result = patch(Map.of("categoryId", UUID.randomUUID()), "/products/{id}", created.path("id").asString());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void updateProduct_shouldChangeNothing_whenCategoryMissing() {
        var created = body(post(newProduct("SKU-8105"), "/products"));
        var productId = created.path("id").asString();

        patch(Map.of("categoryId", UUID.randomUUID()), "/products/{id}", productId);

        var stored = body(get("/products/{id}", productId));
        assertThat(stored.path("categoryId").asString()).isEqualTo(categoryId.toString());
        assertThat(stored.path("version").asLong()).isEqualTo(created.path("version").asLong());
        assertThat(productChangedPayloads()).hasSize(1);
    }

    @Test
    void updateProduct_shouldNotApplyActive_whenCategoryMissingInSamePatch() {
        var created = body(post(newProduct("SKU-8106"), "/products"));
        var productId = created.path("id").asString();

        patch(Map.of("active", false, "categoryId", UUID.randomUUID()), "/products/{id}", productId);

        assertThat(body(get("/products/{id}", productId)).path("active").asBoolean()).isTrue();
    }

    @Test
    void updateProduct_shouldBumpVersionOnceAndWriteOneEvent_whenActiveAndCategoryChangeTogether() {
        var created = body(post(newProduct("SKU-8107"), "/products"));
        var otherCategoryId = database.insertCategory("CAT-OTHER");

        var updated = body(patch(Map.of("active", false, "categoryId", otherCategoryId), "/products/{id}",
                created.path("id").asString()));

        assertThat(updated.path("active").asBoolean()).isFalse();
        assertThat(updated.path("categoryId").asString()).isEqualTo(otherCategoryId.toString());
        assertThat(updated.path("version").asLong()).isEqualTo(created.path("version").asLong() + 1);
        var events = productChangedPayloads();
        assertThat(events).hasSize(2);
        assertThat(events.getLast().path("active").asBoolean()).isFalse();
        assertThat(events.getLast().path("categoryId").asString()).isEqualTo(otherCategoryId.toString());
    }

    @Test
    void updateProduct_shouldChangeNothingAndWriteNoEvent_whenBodyEmpty() {
        var created = body(post(newProduct("SKU-8108"), "/products"));

        var result = patch(Map.of(), "/products/{id}", created.path("id").asString());

        assertThat(result).hasStatus(HttpStatus.OK);
        var unchanged = body(result);
        assertThat(unchanged.path("version").asLong()).isEqualTo(created.path("version").asLong());
        assertThat(unchanged.path("active").asBoolean()).isTrue();
        assertThat(unchanged.path("categoryId").asString()).isEqualTo(categoryId.toString());
        assertThat(productChangedPayloads()).hasSize(1);
    }

    @Test
    void updateProduct_shouldKeepCategory_whenOnlyActiveSent() {
        var created = body(post(newProduct("SKU-8109"), "/products"));

        var updated = body(patch(Map.of("active", false), "/products/{id}", created.path("id").asString()));

        assertThat(updated.path("categoryId").asString()).isEqualTo(categoryId.toString());
    }

    private String createProduct(String externalId) {
        var result = post(newProduct(externalId), "/products");
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return body(result)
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

    private MvcTestResult postWithToken(UnaryOperator<JWTClaimsSet.Builder> claims) {
        return mvc.post()
                .uri("/products")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.token(claims))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(newProduct("SKU-9001")))
                .exchange();
    }

    private Map<String, Object> newProduct(String externalId) {
        return Map.of("externalId", externalId, "categoryId", categoryId, "name", "Sunflower oil 1 L", "baseUnitName", "bottle");
    }

    private static Map<String, Object> unit(String name, String coefficient) {
        return Map.of("name", name, "coefficient", coefficient);
    }
}
