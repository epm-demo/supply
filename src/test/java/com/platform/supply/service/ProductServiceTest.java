package com.platform.supply.service;

import static com.platform.supply.fixture.EntityFixtures.BASE_UNIT_NAME;
import static com.platform.supply.fixture.EntityFixtures.PRODUCT_EXTERNAL_ID;
import static com.platform.supply.fixture.EntityFixtures.PRODUCT_NAME;
import static com.platform.supply.fixture.EntityFixtures.addPersistedUnit;
import static com.platform.supply.fixture.EntityFixtures.persistedProduct;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.platform.supply.domain.PriceTypeRepository;
import com.platform.supply.domain.Product;
import com.platform.supply.domain.ProductRepository;
import com.platform.supply.domain.ProductUnit;
import com.platform.supply.service.outbox.OutboxWriter;
import com.platform.supply.fixture.EntityFixtures;
import com.platform.supply.service.payload.ProductChangedPayload;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    private static final UUID PRODUCT_ID = UUID.fromString("3c8a1f52-7d4e-4b19-a6c2-8e0f5d3b7a91");
    private static final UUID BASE_UNIT_ID = UUID.fromString("a1d46b3e-2c7f-4e91-8b05-6f3a9d2c7e12");
    private static final UUID BOX_UNIT_ID = UUID.fromString("b7c9e2f0-5a1d-4c38-9e67-0d4b8a3f1c54");
    private static final UUID PRICE_TYPE_ID = UUID.fromString("9f1e3a27-4b6d-4c5e-8a10-3e7f2d6b9c88");
    private static final long VERSION = 7L;
    private static final Function<Product, Product> IDENTITY_VIEW = Function.identity();

    @Mock
    private ProductRepository productRepository;

    @Mock
    private PriceTypeRepository priceTypeRepository;

    @Mock
    private OutboxWriter outboxWriter;

    @InjectMocks
    private ProductService productService;

    @Captor
    private ArgumentCaptor<Object> payloadCaptor;

    private Product product;

    @BeforeEach
    void setUp() {
        product = persistedProduct(PRODUCT_ID, BASE_UNIT_ID, VERSION);
    }

    @Test
    void createProduct_shouldThrowConflict_whenExternalIdAlreadyExists() {
        when(productRepository.existsByExternalId(PRODUCT_EXTERNAL_ID)).thenReturn(true);

        assertThatThrownBy(() -> productService.createProduct(newProduct(), IDENTITY_VIEW))
                .isInstanceOf(ResourceConflictException.class)
                .hasMessageContaining(PRODUCT_EXTERNAL_ID);
        verify(productRepository, never()).save(any());
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void createProduct_shouldSaveProductWithSingleBaseUnit_whenExternalIdIsNew() {
        stubSaveAssigningIds();

        var created = productService.createProduct(newProduct(), IDENTITY_VIEW);

        assertThat(created.getExternalId()).isEqualTo(PRODUCT_EXTERNAL_ID);
        assertThat(created.getName()).isEqualTo(PRODUCT_NAME);
        assertThat(created.isActive()).isTrue();
        assertThat(created.getUnits()).singleElement().satisfies(unit -> {
            assertThat(unit.getName()).isEqualTo(BASE_UNIT_NAME);
            assertThat(unit.getCoefficient()).isEqualByComparingTo(BigDecimal.ONE);
            assertThat(unit.isBase()).isTrue();
        });
    }

    @Test
    void createProduct_shouldAppendProductChanged_whenProductCreated() {
        stubSaveAssigningIds();

        productService.createProduct(newProduct(), IDENTITY_VIEW);

        assertThat(capturedProductChanged()).isEqualTo(new ProductChangedPayload(PRODUCT_ID, PRODUCT_EXTERNAL_ID,
                PRODUCT_NAME, true, 0L, List.of(new ProductChangedPayload.Unit(BASE_UNIT_ID, BASE_UNIT_NAME, "1", true)),
                List.of()));
    }

    @Test
    void createProduct_shouldReturnViewOfCreatedProduct_whenProductCreated() {
        stubSaveAssigningIds();

        var view = productService.createProduct(newProduct(), Product::getId);

        assertThat(view).isEqualTo(PRODUCT_ID);
    }

    @Test
    void listProducts_shouldReturnViewsInCreationOrder_whenProductsExist() {
        var other = persistedProduct(UUID.randomUUID(), UUID.randomUUID(), 1L);
        when(productRepository.findAll(Sort.by("createdAt"))).thenReturn(List.of(product, other));

        var ids = productService.listProducts(Product::getId);

        assertThat(ids).containsExactly(PRODUCT_ID, other.getId());
    }

    @Test
    void getProduct_shouldReturnView_whenProductExists() {
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.of(product));

        var view = productService.getProduct(PRODUCT_ID, Product::getExternalId);

        assertThat(view).isEqualTo(PRODUCT_EXTERNAL_ID);
    }

    @Test
    void getProduct_shouldThrowNotFound_whenProductMissing() {
        when(productRepository.findById(PRODUCT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getProduct(PRODUCT_ID, IDENTITY_VIEW))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(PRODUCT_ID.toString());
    }

    @Test
    void changeActive_shouldThrowNotFound_whenProductMissing() {
        when(productRepository.findForActiveChangeById(PRODUCT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.changeActive(PRODUCT_ID, false, IDENTITY_VIEW))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void changeActive_shouldDeactivateProduct_whenActiveFlagDiffers() {
        when(productRepository.findForActiveChangeById(PRODUCT_ID)).thenReturn(Optional.of(product));

        var changed = productService.changeActive(PRODUCT_ID, false, IDENTITY_VIEW);

        assertThat(changed.isActive()).isFalse();
    }

    @Test
    void changeActive_shouldAppendProductChangedWithNewFlag_whenActiveFlagDiffers() {
        when(productRepository.findForActiveChangeById(PRODUCT_ID)).thenReturn(Optional.of(product));

        productService.changeActive(PRODUCT_ID, false, IDENTITY_VIEW);

        assertThat(capturedProductChanged().active()).isFalse();
    }

    @Test
    void changeActive_shouldNotAppendEvent_whenActiveFlagUnchanged() {
        when(productRepository.findForActiveChangeById(PRODUCT_ID)).thenReturn(Optional.of(product));

        var unchanged = productService.changeActive(PRODUCT_ID, true, IDENTITY_VIEW);

        assertThat(unchanged.isActive()).isTrue();
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void addUnit_shouldThrowNotFound_whenProductMissing() {
        when(productRepository.findForChangeById(PRODUCT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.addUnit(PRODUCT_ID, boxDefinition("12")))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void addUnit_shouldThrowConflict_whenUnitNameAlreadyUsed() {
        givenProductForChange();

        assertThatThrownBy(() -> productService.addUnit(PRODUCT_ID, new UnitDefinition(BASE_UNIT_NAME, BigDecimal.TEN)))
                .isInstanceOf(ResourceConflictException.class);
        assertThat(product.getUnits()).hasSize(1);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void addUnit_shouldAddNonBaseUnit_whenNameIsFree() {
        givenProductForChange();

        var unit = productService.addUnit(PRODUCT_ID, boxDefinition("12"));

        assertThat(unit.getName()).isEqualTo("box");
        assertThat(unit.getCoefficient()).isEqualByComparingTo("12");
        assertThat(unit.isBase()).isFalse();
        assertThat(product.getUnits()).hasSize(2);
    }

    @Test
    void addUnit_shouldAppendProductChangedWithNewUnit_whenUnitAdded() {
        givenProductForChange();

        productService.addUnit(PRODUCT_ID, boxDefinition("12"));

        assertThat(capturedProductChanged().units())
                .extracting(ProductChangedPayload.Unit::name, ProductChangedPayload.Unit::coefficient,
                        ProductChangedPayload.Unit::base)
                .containsExactly(
                        tuple(BASE_UNIT_NAME, "1", true),
                        tuple("box", "12", false));
    }

    @Test
    void changeUnit_shouldThrowNotFound_whenProductMissing() {
        when(productRepository.findForChangeById(PRODUCT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.changeUnit(PRODUCT_ID, BOX_UNIT_ID, boxDefinition("6")))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void changeUnit_shouldThrowNotFound_whenUnitMissing() {
        givenProductForChange();

        assertThatThrownBy(() -> productService.changeUnit(PRODUCT_ID, BOX_UNIT_ID, boxDefinition("6")))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(BOX_UNIT_ID.toString());
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void changeUnit_shouldThrowConflict_whenNewNameUsedByAnotherUnit() {
        var box = givenProductWithBox();

        assertThatThrownBy(() -> productService.changeUnit(PRODUCT_ID, BOX_UNIT_ID,
                new UnitDefinition(BASE_UNIT_NAME, new BigDecimal("6"))))
                .isInstanceOf(ResourceConflictException.class);
        assertThat(box.getName()).isEqualTo("box");
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void changeUnit_shouldUpdateCoefficient_whenNameIsKept() {
        givenProductWithBox();

        var unit = productService.changeUnit(PRODUCT_ID, BOX_UNIT_ID, boxDefinition("6"));

        assertThat(unit.getName()).isEqualTo("box");
        assertThat(unit.getCoefficient()).isEqualByComparingTo("6");
    }

    @Test
    void changeUnit_shouldAppendProductChangedWithNewCoefficient_whenUnitChanged() {
        givenProductWithBox();

        productService.changeUnit(PRODUCT_ID, BOX_UNIT_ID, new UnitDefinition("crate", new BigDecimal("24")));

        assertThat(capturedProductChanged().units())
                .contains(new ProductChangedPayload.Unit(BOX_UNIT_ID, "crate", "24", false));
    }

    @Test
    void changeUnit_shouldThrowConflict_whenBaseUnitCoefficientChanges() {
        givenProductForChange();

        assertThatThrownBy(() -> productService.changeUnit(PRODUCT_ID, BASE_UNIT_ID,
                new UnitDefinition(BASE_UNIT_NAME, new BigDecimal("2"))))
                .isInstanceOf(ResourceConflictException.class);
        assertThat(baseUnit().getCoefficient()).isEqualByComparingTo(BigDecimal.ONE);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void changeUnit_shouldRenameBaseUnit_whenCoefficientStaysOne() {
        givenProductForChange();

        var unit = productService.changeUnit(PRODUCT_ID, BASE_UNIT_ID, new UnitDefinition("flask", new BigDecimal("1.000")));

        assertThat(unit.getName()).isEqualTo("flask");
        assertThat(unit.isBase()).isTrue();
        assertThat(capturedProductChanged().units())
                .containsExactly(new ProductChangedPayload.Unit(BASE_UNIT_ID, "flask", "1", true));
    }

    @Test
    void deleteUnit_shouldThrowNotFound_whenProductMissing() {
        when(productRepository.findForChangeById(PRODUCT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.deleteUnit(PRODUCT_ID, BOX_UNIT_ID))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void deleteUnit_shouldThrowNotFound_whenUnitMissing() {
        givenProductForChange();

        assertThatThrownBy(() -> productService.deleteUnit(PRODUCT_ID, BOX_UNIT_ID))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void deleteUnit_shouldThrowConflict_whenUnitIsBase() {
        givenProductForChange();

        assertThatThrownBy(() -> productService.deleteUnit(PRODUCT_ID, BASE_UNIT_ID))
                .isInstanceOf(ResourceConflictException.class);
        assertThat(product.getUnits()).hasSize(1);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void deleteUnit_shouldRemoveUnit_whenUnitIsNotBase() {
        givenProductWithBox();

        productService.deleteUnit(PRODUCT_ID, BOX_UNIT_ID);

        assertThat(product.getUnits()).extracting(ProductUnit::getId).containsExactly(BASE_UNIT_ID);
    }

    @Test
    void deleteUnit_shouldAppendProductChangedWithoutRemovedUnit_whenUnitDeleted() {
        givenProductWithBox();

        productService.deleteUnit(PRODUCT_ID, BOX_UNIT_ID);

        assertThat(capturedProductChanged().units()).extracting(ProductChangedPayload.Unit::unitId)
                .containsExactly(BASE_UNIT_ID);
    }

    @Test
    void setPrice_shouldThrowNotFound_whenProductMissing() {
        when(productRepository.findForChangeById(PRODUCT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.setPrice(PRODUCT_ID, PRICE_TYPE_ID, new BigDecimal("850.00")))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void setPrice_shouldThrowNotFound_whenPriceTypeMissing() {
        givenProductForChange();
        when(priceTypeRepository.existsById(PRICE_TYPE_ID)).thenReturn(false);

        assertThatThrownBy(() -> productService.setPrice(PRODUCT_ID, PRICE_TYPE_ID, new BigDecimal("850.00")))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(PRICE_TYPE_ID.toString());
        assertThat(product.getPrices()).isEmpty();
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void setPrice_shouldStorePrice_whenPriceTypeExists() {
        givenProductForChange();
        when(priceTypeRepository.existsById(PRICE_TYPE_ID)).thenReturn(true);

        var price = productService.setPrice(PRODUCT_ID, PRICE_TYPE_ID, new BigDecimal("850.00"));

        assertThat(price.getPriceTypeId()).isEqualTo(PRICE_TYPE_ID);
        assertThat(price.getPrice()).isEqualByComparingTo("850.00");
    }

    @Test
    void setPrice_shouldKeepOnePricePerPriceType_whenPriceReplaced() {
        givenProductForChange();
        when(priceTypeRepository.existsById(PRICE_TYPE_ID)).thenReturn(true);
        productService.setPrice(PRODUCT_ID, PRICE_TYPE_ID, new BigDecimal("850.00"));

        productService.setPrice(PRODUCT_ID, PRICE_TYPE_ID, new BigDecimal("900.00"));

        assertThat(product.getPrices()).singleElement()
                .satisfies(price -> assertThat(price.getPrice()).isEqualByComparingTo("900.00"));
    }

    @Test
    void setPrice_shouldAppendProductChangedWithMoneyFormattedPrice_whenPriceSet() {
        givenProductForChange();
        when(priceTypeRepository.existsById(PRICE_TYPE_ID)).thenReturn(true);

        productService.setPrice(PRODUCT_ID, PRICE_TYPE_ID, new BigDecimal("850"));

        assertThat(capturedProductChanged().prices())
                .containsExactly(new ProductChangedPayload.Price(PRICE_TYPE_ID, "850.00"));
    }

    private NewProduct newProduct() {
        return new NewProduct(PRODUCT_EXTERNAL_ID, PRODUCT_NAME, true, BASE_UNIT_NAME);
    }

    private static UnitDefinition boxDefinition(String coefficient) {
        return new UnitDefinition("box", new BigDecimal(coefficient));
    }

    private void stubSaveAssigningIds() {
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> {
            Product saved = invocation.getArgument(0);
            EntityFixtures.withId(saved, PRODUCT_ID);
            EntityFixtures.withId(saved.getUnits().getFirst(), BASE_UNIT_ID);
            ReflectionTestUtils.setField(saved, "version", 0L);
            return saved;
        });
    }

    private void givenProductForChange() {
        when(productRepository.findForChangeById(PRODUCT_ID)).thenReturn(Optional.of(product));
    }

    private ProductUnit givenProductWithBox() {
        givenProductForChange();
        return addPersistedUnit(product, BOX_UNIT_ID, "box", "12");
    }

    private ProductUnit baseUnit() {
        return product.findUnit(BASE_UNIT_ID).orElseThrow();
    }

    private ProductChangedPayload capturedProductChanged() {
        verify(outboxWriter).append(eq(ProductChangedPayload.EVENT_TYPE), eq(PRODUCT_ID), payloadCaptor.capture());
        verify(outboxWriter).append(anyString(), any(), any());
        return (ProductChangedPayload) payloadCaptor.getValue();
    }
}
