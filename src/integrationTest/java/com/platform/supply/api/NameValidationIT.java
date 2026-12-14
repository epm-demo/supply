package com.platform.supply.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.platform.supply.support.IntegrationTest;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class NameValidationIT extends IntegrationTest {

    private static final String PADDED_NAME = "  Sunflower oil  ";

    @ParameterizedTest
    @MethodSource("blankNames")
    void create_shouldReturn400Problem_whenNameIsEmptyOrWhitespace(NamedResource resource, String name) {
        var result = create(resource, name);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(body(result).path("status").asInt()).isEqualTo(HttpStatus.BAD_REQUEST.value());
    }

    @ParameterizedTest
    @EnumSource(NamedResource.class)
    void create_shouldAccept_whenNameHasSurroundingSpacesAndContent(NamedResource resource) {
        var result = create(resource, PADDED_NAME);

        assertThat(result).hasStatus(HttpStatus.CREATED);
    }

    private static Stream<Arguments> blankNames() {
        return Stream.of(NamedResource.values())
                .flatMap(resource -> Stream.of("", " ", " \t\n ", "\u00A0", "\u2003", "\u3000", " \u3000\u00A0 ")
                        .map(name -> arguments(resource, name)));
    }

    private MvcTestResult create(NamedResource resource, String name) {
        return switch (resource) {
            case CATEGORY -> post(Map.of("externalId", "CAT-NAME", "name", name), "/categories");
            case PRODUCT -> post(product(name, "bottle"), "/products");
            case BASE_UNIT -> post(product("Sunflower oil", name), "/products");
            case UNIT -> post(Map.of("name", name, "coefficient", "12"), "/products/{id}/units", existingProductId());
            case PRICE_TYPE -> post(Map.of("externalId", "PT-NAME", "name", name), "/price-types");
            case CLIENT -> post(Map.of("externalId", "CL-NAME", "name", name, "email", "name@example.com",
                    "address", "1 Market street", "priceTypeId", database.insertPriceType("PT-CLIENT").toString()),
                    "/clients");
        };
    }

    private Map<String, Object> product(String name, String baseUnitName) {
        return Map.of("externalId", "SKU-NAME", "categoryId", categoryId, "name", name, "baseUnitName",
                baseUnitName);
    }

    private String existingProductId() {
        return database.insertProduct("SKU-UNIT-NAME")
                .toString();
    }

    enum NamedResource {
        CATEGORY,
        PRODUCT,
        BASE_UNIT,
        UNIT,
        PRICE_TYPE,
        CLIENT
    }
}
