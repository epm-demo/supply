package com.platform.supply.fixture;

import com.platform.supply.domain.Client;
import com.platform.supply.domain.Product;
import com.platform.supply.domain.ProductUnit;
import com.platform.supply.domain.PurchaseOrder;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.test.util.ReflectionTestUtils;

public final class EntityFixtures {

    public static final String PRODUCT_EXTERNAL_ID = "SKU-1001";
    public static final String PRODUCT_NAME = "Sunflower oil 1 L";
    public static final String BASE_UNIT_NAME = "bottle";
    public static final String SOURCE_ORDER_ID = "SF-2026-000318";
    public static final String CURRENCY = "KZT";

    private EntityFixtures() {
    }

    public static <T> T withId(T entity, UUID id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }

    public static Product persistedProduct(UUID productId, UUID baseUnitId, long version) {
        var product = withId(new Product(PRODUCT_EXTERNAL_ID, PRODUCT_NAME, true, BASE_UNIT_NAME), productId);
        withId(product.getUnits().getFirst(), baseUnitId);
        ReflectionTestUtils.setField(product, "version", version);
        return product;
    }

    public static ProductUnit addPersistedUnit(Product product, UUID unitId, String name, String coefficient) {
        return withId(product.addUnit(name, new BigDecimal(coefficient)), unitId);
    }

    public static Client persistedClient(UUID clientId, UUID priceTypeId) {
        return withId(new Client("CL-00042", "Corner store", "shop@example.com", "Main street 1", priceTypeId), clientId);
    }

    public static PurchaseOrder pendingOrder(UUID orderId, UUID clientId, UUID productId) {
        var order = withId(new PurchaseOrder(SOURCE_ORDER_ID, clientId, CURRENCY), orderId);
        order.addLine(productId, "box", new BigDecimal("12.000000"), new BigDecimal("2.000000"),
                new BigDecimal("10200.00"));
        return order;
    }
}
