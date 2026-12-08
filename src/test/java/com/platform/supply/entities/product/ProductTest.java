package com.platform.supply.entities.product;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProductTest {

    private final Product product = new Product("SKU-1001", UUID.randomUUID(), "Sunflower oil 1 L", "bottle");

    @Test
    void constructor_shouldCreateSingleBaseUnitWithCoefficientOne_whenProductCreated() {
        assertThat(product.getUnits())
                .singleElement()
                .satisfies(unit -> {
                    assertThat(unit.getName()).isEqualTo("bottle");
                    assertThat(unit.isBase()).isTrue();
                    assertThat(unit.getCoefficient()).isEqualByComparingTo(BigDecimal.ONE);
                });
    }

    @Test
    void setPrice_shouldReplaceExistingPrice_whenPriceTypeAlreadyPriced() {
        var priceTypeId = UUID.randomUUID();
        product.setPrice(priceTypeId, new BigDecimal("850.00"));

        product.setPrice(priceTypeId, new BigDecimal("900.00"));

        assertThat(product.getPrices())
                .singleElement()
                .satisfies(price -> assertThat(price.getPrice()).isEqualByComparingTo("900.00"));
    }
}
