package com.platform.supply.service.product;

import static com.platform.supply.fixture.EntityFixtures.BASE_UNIT_NAME;
import static com.platform.supply.fixture.EntityFixtures.CATEGORY_ID;
import static com.platform.supply.fixture.EntityFixtures.addPersistedUnit;
import static com.platform.supply.fixture.EntityFixtures.persistedProduct;
import static com.platform.supply.fixture.EntityFixtures.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.platform.supply.dto.ProductPriceRequestDto;
import com.platform.supply.dto.ProductUnitRequestDto;
import com.platform.supply.entities.category.Category;
import com.platform.supply.entities.pricetype.PriceType;
import com.platform.supply.entities.product.Product;
import com.platform.supply.entities.product.ProductUnit;
import com.platform.supply.repositories.CategoryRepository;
import com.platform.supply.repositories.PriceTypeRepository;
import com.platform.supply.repositories.ProductRepository;
import com.platform.supply.service.exceptions.ResourceConflictException;
import com.platform.supply.service.outbox.OutboxWriter;
import com.platform.supply.service.payload.ProductChangedPayload;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    private static final UUID PRODUCT_ID = UUID.fromString("3c8a1f52-7d4e-4b19-a6c2-8e0f5d3b7a91");
    private static final UUID BASE_UNIT_ID = UUID.fromString("a1d46b3e-2c7f-4e91-8b05-6f3a9d2c7e12");
    private static final UUID BOX_UNIT_ID = UUID.fromString("b7c9e2f0-5a1d-4c38-9e67-0d4b8a3f1c54");

    private static final UUID DEFAULT_PRICE_TYPE_ID = UUID.fromString("9f1e3a27-4b6d-4c5e-8a10-3e7f2d6b9c88");
    private static final UUID OTHER_PRICE_TYPE_ID = UUID.fromString("c2a8d4f6-7e1b-4d93-a5c0-1b9e6f3a8d27");

    @Mock
    private ProductRepository productRepository;

    @Mock
    private PriceTypeRepository priceTypeRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private OutboxWriter outboxWriter;

    @Spy
    private ProductMapper productMapper = new ProductMapper();

    @InjectMocks
    private ProductService productService;

    @Captor
    private ArgumentCaptor<Object> payloadCaptor;

    private Product product;

    @BeforeEach
    void setUp() {
        product = persistedProduct(PRODUCT_ID, BASE_UNIT_ID, 7L);
        when(productRepository.findForChangeById(PRODUCT_ID)).thenReturn(Optional.of(product));
    }

    @Test
    void changeUnit_shouldRenameBaseUnitAndPublishIt_whenCoefficientStaysOne() {
        givenCategoryExists();

        var unit = productService.changeUnit(PRODUCT_ID, BASE_UNIT_ID, new ProductUnitRequestDto("flask", "1.000"));

        assertThat(unit.getName()).isEqualTo("flask");
        assertThat(unit.getBase()).isTrue();
        assertThat(capturedProductChanged().units())
                .containsExactly(new ProductChangedPayload.Unit(BASE_UNIT_ID, "flask", "1", true));
    }

    @Test
    void changeUnit_shouldThrowConflictAndKeepUnit_whenNewNameUsedByAnotherUnit() {
        var box = addBox();

        assertThatThrownBy(() -> productService.changeUnit(PRODUCT_ID, BOX_UNIT_ID,
                new ProductUnitRequestDto(BASE_UNIT_NAME, "6")))
                .isInstanceOf(ResourceConflictException.class);
        assertThat(box.getName()).isEqualTo("box");
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void changeUnit_shouldUpdateCoefficient_whenNameIsKept() {
        givenCategoryExists();
        addBox();

        var unit = productService.changeUnit(PRODUCT_ID, BOX_UNIT_ID, new ProductUnitRequestDto("box", "6"));

        assertThat(unit.getName()).isEqualTo("box");
        assertThat(unit.getCoefficient()).isEqualTo("6");
    }

    @Test
    void setPrice_shouldPublishDefaultFlag_whenPriceBelongsToDefaultPriceType() {
        givenCategoryExists();
        when(priceTypeRepository.existsById(DEFAULT_PRICE_TYPE_ID)).thenReturn(true);
        when(priceTypeRepository.existsById(OTHER_PRICE_TYPE_ID)).thenReturn(true);
        when(priceTypeRepository.findByIsDefaultTrue())
                .thenReturn(Optional.of(withId(new PriceType("PT-DEFAULT", "Default", true), DEFAULT_PRICE_TYPE_ID)));

        productService.setPrice(PRODUCT_ID, OTHER_PRICE_TYPE_ID, new ProductPriceRequestDto("900"));
        productService.setPrice(PRODUCT_ID, DEFAULT_PRICE_TYPE_ID, new ProductPriceRequestDto("850"));

        var prices = capturedProductChanged(2).getLast().prices();
        assertThat(prices).containsExactlyInAnyOrder(
                new ProductChangedPayload.Price(DEFAULT_PRICE_TYPE_ID, "850.00", true),
                new ProductChangedPayload.Price(OTHER_PRICE_TYPE_ID, "900.00", false));
    }

    private void givenCategoryExists() {
        when(categoryRepository.findById(CATEGORY_ID))
                .thenReturn(
                        Optional.of(withId(new Category("CAT-001", "Oils and fats", Optional.empty()), CATEGORY_ID)));
    }

    private ProductUnit addBox() {
        return addPersistedUnit(product, BOX_UNIT_ID, "box", "12");
    }

    private List<ProductChangedPayload> capturedProductChanged(int times) {
        verify(outboxWriter, times(times)).append(eq(ProductChangedPayload.EVENT_TYPE), payloadCaptor.capture());
        return payloadCaptor.getAllValues()
                .stream()
                .map(ProductChangedPayload.class::cast)
                .toList();
    }

    private ProductChangedPayload capturedProductChanged() {
        verify(outboxWriter).append(eq(ProductChangedPayload.EVENT_TYPE), payloadCaptor.capture());
        return (ProductChangedPayload) payloadCaptor.getValue();
    }
}
