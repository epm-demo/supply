package com.platform.supply.service.product;

import static com.platform.supply.fixture.EntityFixtures.addPersistedUnit;
import static com.platform.supply.fixture.EntityFixtures.CATEGORY_ID;
import static com.platform.supply.fixture.EntityFixtures.persistedProduct;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.platform.supply.dto.ProductPriceDto;
import com.platform.supply.dto.ProductUnitDto;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProductMapperTest {

    private static final UUID PRODUCT_ID = UUID.fromString("3c8a1f52-7d4e-4b19-a6c2-8e0f5d3b7a91");
    private static final UUID BASE_UNIT_ID = UUID.fromString("a1d46b3e-2c7f-4e91-8b05-6f3a9d2c7e12");
    private static final UUID BOX_UNIT_ID = UUID.fromString("b7c9e2f0-5a1d-4c38-9e67-0d4b8a3f1c54");
    private static final UUID PRICE_TYPE_ID = UUID.fromString("9f1e3a27-4b6d-4c5e-8a10-3e7f2d6b9c88");

    private final ProductMapper mapper = new ProductMapper();

    @Test
    void toDto_shouldCarryCategoryId_whenProductHasCategory() {
        var product = persistedProduct(PRODUCT_ID, BASE_UNIT_ID, 3L);

        var dto = mapper.toDto(product);

        assertThat(dto.getCategoryId()).isEqualTo(CATEGORY_ID);
    }

    @Test
    void toDto_shouldFormatUnitCoefficientsAndPrices_whenProductHasUnitsAndPrices() {
        var product = persistedProduct(PRODUCT_ID, BASE_UNIT_ID, 3L);
        addPersistedUnit(product, BOX_UNIT_ID, "box", "12.000000");
        product.setPrice(PRICE_TYPE_ID, new BigDecimal("850.5"));

        var dto = mapper.toDto(product);

        assertThat(dto.getVersion()).isEqualTo(3L);
        assertThat(dto.getUnits())
                .extracting(ProductUnitDto::getId, ProductUnitDto::getCoefficient, ProductUnitDto::getBase)
                .containsExactly(tuple(BASE_UNIT_ID, "1", true), tuple(BOX_UNIT_ID, "12", false));
        assertThat(dto.getPrices())
                .extracting(ProductPriceDto::getPriceTypeId, ProductPriceDto::getPrice)
                .containsExactly(tuple(PRICE_TYPE_ID, "850.50"));
    }
}
