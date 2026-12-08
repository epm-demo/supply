package com.platform.supply.service.payload;

import static com.platform.supply.fixture.EntityFixtures.BASE_UNIT_NAME;
import static com.platform.supply.fixture.EntityFixtures.CURRENCY;
import static com.platform.supply.fixture.EntityFixtures.PRODUCT_EXTERNAL_ID;
import static com.platform.supply.fixture.EntityFixtures.PRODUCT_NAME;
import static com.platform.supply.fixture.EntityFixtures.SOURCE_ORDER_ID;
import static com.platform.supply.fixture.EntityFixtures.addPersistedUnit;
import static com.platform.supply.fixture.EntityFixtures.pendingOrder;
import static com.platform.supply.fixture.EntityFixtures.persistedClient;
import static com.platform.supply.fixture.EntityFixtures.CATEGORY_ID;
import static com.platform.supply.fixture.EntityFixtures.persistedProduct;
import static com.platform.supply.fixture.EntityFixtures.withId;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PayloadMappingTest {

    private static final String CATEGORY_NAME = "Oils and fats";
    private static final UUID PRODUCT_ID = UUID.fromString("3c8a1f52-7d4e-4b19-a6c2-8e0f5d3b7a91");
    private static final UUID BASE_UNIT_ID = UUID.fromString("a1d46b3e-2c7f-4e91-8b05-6f3a9d2c7e12");
    private static final UUID BOX_UNIT_ID = UUID.fromString("b7c9e2f0-5a1d-4c38-9e67-0d4b8a3f1c54");
    private static final UUID PRICE_TYPE_ID = UUID.fromString("9f1e3a27-4b6d-4c5e-8a10-3e7f2d6b9c88");
    private static final UUID PARENT_CATEGORY_ID = UUID.fromString("7a1c5e93-2d4b-4f68-8e0a-9b3d6c1f4a52");
    private static final UUID CLIENT_ID = UUID.fromString("5d2b7e64-0c1f-4a8e-b3f9-7a6c2e9d1b40");
    private static final UUID ORDER_ID = UUID.fromString("e4f7c2a9-1b3d-4e6f-8a0c-5d9b2f7e1c34");

    @Test
    void productChangedFrom_shouldCarryWholeProductWithDecimalStrings_whenProductHasUnitsAndPrices() {
        var product = persistedProduct(PRODUCT_ID, BASE_UNIT_ID, 7L);
        addPersistedUnit(product, BOX_UNIT_ID, "box", "12.000000");
        product.setPrice(PRICE_TYPE_ID, new BigDecimal("850"));

        var payload = ProductChangedPayload.from(product, CATEGORY_NAME);

        assertThat(payload).isEqualTo(new ProductChangedPayload(PRODUCT_ID, PRODUCT_EXTERNAL_ID, CATEGORY_ID,
                CATEGORY_NAME, PRODUCT_NAME, true, 7L,
                List.of(new ProductChangedPayload.Unit(BASE_UNIT_ID, BASE_UNIT_NAME, "1", true),
                        new ProductChangedPayload.Unit(BOX_UNIT_ID, "box", "12", false)),
                List.of(new ProductChangedPayload.Price(PRICE_TYPE_ID, "850.00"))));
    }

    @Test
    void productChangedFrom_shouldCarryCurrentCategoryId_whenProductMovedToOtherCategory() {
        var product = persistedProduct(PRODUCT_ID, BASE_UNIT_ID, 7L);
        product.changeCategory(PARENT_CATEGORY_ID);

        var payload = ProductChangedPayload.from(product, CATEGORY_NAME);

        assertThat(payload.categoryId()).isEqualTo(PARENT_CATEGORY_ID);
    }

    @Test
    void productChangedFrom_shouldSerializeExactlyContractFields_whenProductGiven() {
        var payload = ProductChangedPayload.from(persistedProduct(PRODUCT_ID, BASE_UNIT_ID, 7L), CATEGORY_NAME);

        var json = new JsonMapper().valueToTree(payload);

        assertThat(json.propertyNames()).containsExactlyInAnyOrder("productId", "externalId", "categoryId",
                "categoryName", "name", "active", "productVersion", "units", "prices");
        assertThat(json.path("categoryName").asString()).isEqualTo(CATEGORY_NAME);
    }

    @Test
    void productChangedFrom_shouldSerializeCategoryIdAsString_whenProductGiven() {
        var payload = ProductChangedPayload.from(persistedProduct(PRODUCT_ID, BASE_UNIT_ID, 7L), CATEGORY_NAME);

        var json = new JsonMapper().valueToTree(payload);

        assertThat(json.path("categoryId").asString()).isEqualTo(CATEGORY_ID.toString());
    }

    @Test
    void clientChangedFrom_shouldCarryClientIdNameEmailAndPriceType_whenClientGiven() {
        var client = persistedClient(CLIENT_ID, PRICE_TYPE_ID);

        var payload = ClientChangedPayload.from(client);

        assertThat(payload).isEqualTo(new ClientChangedPayload(CLIENT_ID, "Corner store", "shop@example.com", PRICE_TYPE_ID));
    }

    @Test
    void clientChangedFrom_shouldSerializeExactlyContractFields_whenClientGiven() {
        var payload = ClientChangedPayload.from(persistedClient(CLIENT_ID, PRICE_TYPE_ID));

        var json = new JsonMapper().valueToTree(payload);

        assertThat(json.propertyNames()).containsExactlyInAnyOrder("clientId", "name", "email", "priceTypeId");
        assertThat(json.path("clientId").asString()).isEqualTo(CLIENT_ID.toString());
        assertThat(json.path("name").asString()).isEqualTo("Corner store");
        assertThat(json.path("email").asString()).isEqualTo("shop@example.com");
        assertThat(json.path("priceTypeId").asString()).isEqualTo(PRICE_TYPE_ID.toString());
    }

    @Test
    void orderAcceptedFrom_shouldFormatLineDecimalsAsStrings_whenOrderHasLines() {
        var order = pendingOrder(ORDER_ID, CLIENT_ID, PRODUCT_ID);
        order.addLine(PRODUCT_ID, "bottle", new BigDecimal("1.000000"), new BigDecimal("0.500000"),
                new BigDecimal("850.5"));

        var payload = OrderAcceptedPayload.from(order);

        assertThat(payload).isEqualTo(new OrderAcceptedPayload(ORDER_ID, SOURCE_ORDER_ID, CLIENT_ID, CURRENCY, List.of(
                new OrderAcceptedPayload.Line(PRODUCT_ID, "box", "12", "2", "10200.00"),
                new OrderAcceptedPayload.Line(PRODUCT_ID, "bottle", "1", "0.5", "850.50"))));
    }

    @Test
    void orderRejectedFrom_shouldCarryStoredReason_whenOrderRejectedWithReason() {
        var order = pendingOrder(ORDER_ID, CLIENT_ID, PRODUCT_ID);
        order.reject("Out of season");

        var payload = OrderRejectedPayload.from(order);

        assertThat(payload).isEqualTo(new OrderRejectedPayload(ORDER_ID, SOURCE_ORDER_ID, CLIENT_ID, "Out of season"));
    }

    @Test
    void orderRejectedFrom_shouldCarryNullReason_whenOrderRejectedWithoutReason() {
        var order = pendingOrder(ORDER_ID, CLIENT_ID, PRODUCT_ID);
        order.reject();

        var payload = OrderRejectedPayload.from(order);

        assertThat(payload.reason()).isNull();
    }

    @Test
    void forUnstoredOrder_shouldHaveNullOrderIdAndEchoClientId_whenOrderNotStored() {
        var payload = OrderRejectedPayload.forUnstoredOrder(SOURCE_ORDER_ID, CLIENT_ID, "Unknown client " + CLIENT_ID);

        assertThat(payload).isEqualTo(
                new OrderRejectedPayload(null, SOURCE_ORDER_ID, CLIENT_ID, "Unknown client " + CLIENT_ID));
    }
}
