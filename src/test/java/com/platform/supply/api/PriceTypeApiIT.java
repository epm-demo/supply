package com.platform.supply.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class PriceTypeApiIT extends IntegrationTest {

    @Test
    void createPriceType_shouldReturnCreatedPriceType_whenValid() {
        var result = post(priceType("PT-RETAIL", true), "/price-types");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        var priceType = body(result);
        assertThat(priceType.path("id").asString()).isNotBlank();
        assertThat(priceType.path("externalId").asString()).isEqualTo("PT-RETAIL");
        assertThat(priceType.path("isDefault").asBoolean()).isTrue();
    }

    @Test
    void createPriceType_shouldDefaultToNonDefault_whenIsDefaultOmitted() {
        var result = post(Map.of("externalId", "PT-WHOLESALE", "name", "Wholesale"), "/price-types");

        assertThat(body(result).path("isDefault").asBoolean()).isFalse();
    }

    @Test
    void createPriceType_shouldReturn409_whenExternalIdTaken() {
        post(priceType("PT-RETAIL", false), "/price-types");

        var result = post(priceType("PT-RETAIL", false), "/price-types");

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void createPriceType_shouldReturn409_whenDefaultAlreadyExists() {
        post(priceType("PT-RETAIL", true), "/price-types");

        var result = post(priceType("PT-WHOLESALE", true), "/price-types");

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void createPriceType_shouldReturn400_whenNameMissing() {
        var result = post(Map.of("externalId", "PT-RETAIL"), "/price-types");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void listPriceTypes_shouldReturnAllPriceTypes_whenPriceTypesExist() {
        post(priceType("PT-RETAIL", true), "/price-types");
        post(priceType("PT-WHOLESALE", false), "/price-types");

        var priceTypes = body(get("/price-types"));

        assertThat(priceTypes.valueStream().map(priceType -> priceType.path("externalId").asString()))
                .containsExactlyInAnyOrder("PT-RETAIL", "PT-WHOLESALE");
    }

    @Test
    void listPriceTypes_shouldReturn401_whenTokenMissing() {
        var result = mvc.get()
                .uri("/price-types")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private static Map<String, Object> priceType(String externalId, boolean isDefault) {
        return Map.of("externalId", externalId, "name", "Price " + externalId, "isDefault", isDefault);
    }
}
