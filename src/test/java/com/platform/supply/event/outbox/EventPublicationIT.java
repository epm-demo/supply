package com.platform.supply.event.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.support.DatabaseFixture.OrderRow;
import com.platform.supply.support.IntegrationTest;
import com.platform.supply.support.MessageBus;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import software.amazon.awssdk.services.sqs.model.Message;
import tools.jackson.databind.JsonNode;

class EventPublicationIT extends IntegrationTest {

    private static final String PRODUCT_CHANGED = "ProductChanged";
    private static final String CLIENT_CHANGED = "ClientChanged";
    private static final String ORDER_ACCEPTED = "OrderAccepted";
    private static final String ORDER_REJECTED = "OrderRejected";
    private static final Instant ORDER_CREATED_AT = Instant.parse("2026-11-10T08:00:00Z");

    @Autowired
    private OutboxPublisher publisher;

    @Test
    void createProduct_shouldDeliverProductChangedToStorefront_whenProductCreated() {
        var product = body(post(newProduct("SKU-E2E-1"), "/products"));

        publishOutbox();

        var payload = receiveSingle(MessageBus.STOREFRONT_QUEUE, PRODUCT_CHANGED);
        assertThat(payload.path("productId").asString()).isEqualTo(product.path("id").asString());
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("productId", "externalId", "categoryId",
                "categoryName", "name", "active", "productVersion", "units", "prices");
        assertThat(payload.path("categoryId").asString()).isEqualTo(categoryId.toString());
        assertThat(payload.path("categoryName").asString()).isEqualTo("Category CAT-DEFAULT");
        assertThat(payload.path("externalId").asString()).isEqualTo("SKU-E2E-1");
        assertThat(payload.path("name").asString()).isEqualTo("Sunflower oil 1 L");
        assertThat(payload.path("active").asBoolean()).isTrue();
        assertThat(payload.path("productVersion").isIntegralNumber()).isTrue();
        assertThat(payload.path("units"))
                .singleElement()
                .satisfies(unit -> {
                    assertThat(unit.path("unitId").asString()).isEqualTo(product.path("units").get(0).path("id").asString());
                    assertThat(unit.path("name").asString()).isEqualTo("bottle");
                    assertThat(unit.path("coefficient").asString()).isEqualTo("1");
                    assertThat(unit.path("base").asBoolean()).isTrue();
                });
        assertThat(payload.path("prices").isArray()).isTrue();
        assertThat(payload.path("prices").isEmpty()).isTrue();
    }

    @Test
    void setProductPrice_shouldDeliverProductChangedWithPriceToStorefront_whenPriceSet() {
        var productId = createProductAndDiscardEvents("SKU-E2E-2");
        var priceTypeId = database.insertPriceType("PT-RETAIL");

        put(Map.of("price", "850.00"), "/products/{id}/prices/{priceTypeId}", productId, priceTypeId);
        publishOutbox();

        var payload = receiveSingle(MessageBus.STOREFRONT_QUEUE, PRODUCT_CHANGED);
        assertThat(payload.path("productId").asString()).isEqualTo(productId);
        assertThat(payload.path("prices"))
                .singleElement()
                .satisfies(price -> {
                    assertThat(price.path("priceTypeId").asString()).isEqualTo(priceTypeId.toString());
                    assertThat(price.path("price").isString()).isTrue();
                    assertThat(price.path("price").asString()).isEqualTo("850.00");
                });
    }

    @Test
    void updateProduct_shouldDeliverProductChangedWithHigherVersion_whenActiveChanged() {
        var created = body(post(newProduct("SKU-E2E-3"), "/products"));
        publishOutbox();
        var createdVersion = receiveSingle(MessageBus.STOREFRONT_QUEUE, PRODUCT_CHANGED)
                .path("productVersion")
                .asLong();

        patch(Map.of("active", false), "/products/{id}", created.path("id").asString());
        publishOutbox();

        var payload = receiveSingle(MessageBus.STOREFRONT_QUEUE, PRODUCT_CHANGED);
        assertThat(payload.path("active").asBoolean()).isFalse();
        assertThat(payload.path("productVersion").asLong()).isGreaterThan(createdVersion);
    }

    @Test
    void updateProduct_shouldDeliverNothing_whenActiveUnchanged() {
        var productId = createProductAndDiscardEvents("SKU-E2E-4");

        var result = patch(Map.of("active", true), "/products/{id}", productId);
        publishOutbox();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(bus.receiveAll(MessageBus.STOREFRONT_QUEUE)).isEmpty();
    }

    @Test
    void createClient_shouldDeliverClientChangedToStorefront_whenClientCreated() {
        var priceTypeId = database.insertPriceType("PT-RETAIL");
        var client = body(post(Map.of("externalId", "CL-E2E-1", "name", "Corner shop", "email", "e2e@example.com",
                "address", "1 Market street", "priceTypeId", priceTypeId.toString()), "/clients"));

        publishOutbox();

        var payload = receiveSingle(MessageBus.STOREFRONT_QUEUE, CLIENT_CHANGED);
        assertThat(payload.path("clientId").asString()).isEqualTo(client.path("id").asString());
        assertThat(payload.path("name").asString()).isEqualTo("Corner shop");
        assertThat(payload.path("email").asString()).isEqualTo("e2e@example.com");
        assertThat(payload.path("priceTypeId").asString()).isEqualTo(priceTypeId.toString());
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("clientId", "name", "email", "priceTypeId");
        assertThat(payload.has("externalId")).isFalse();
    }

    @Test
    void createCategory_shouldPublishNothing_whenCategoryCreated() {
        post(Map.of("externalId", "CAT-E2E-1", "name", "Groceries"), "/categories");

        publishOutbox();

        assertThat(bus.receiveAll(MessageBus.STOREFRONT_QUEUE)).isEmpty();
        assertThat(bus.receiveAll(MessageBus.NOTIFICATION_QUEUE)).isEmpty();
        assertThat(bus.receiveAll(MessageBus.REPORT_QUEUE)).isEmpty();
        assertThat(bus.receiveAll(MessageBus.SUPPLY_QUEUE)).isEmpty();
    }

    @Test
    void updateProduct_shouldDeliverProductChangedWithNewCategoryId_whenProductMovedToOtherCategory() {
        var productId = createProductAndDiscardEvents("SKU-E2E-5");
        var otherCategoryId = database.insertCategory("CAT-E2E-OTHER");
        var otherCategoryName = "Category CAT-E2E-OTHER";

        patch(Map.of("categoryId", otherCategoryId), "/products/{id}", productId);
        publishOutbox();

        var payload = receiveSingle(MessageBus.STOREFRONT_QUEUE, PRODUCT_CHANGED);
        assertThat(payload.path("productId").asString()).isEqualTo(productId);
        assertThat(payload.path("categoryId").asString()).isEqualTo(otherCategoryId.toString());
        assertThat(payload.path("categoryName").asString()).isEqualTo(otherCategoryName);
    }

    @Test
    void createProduct_shouldDeliverCategoryIdInProductChanged_whenProductCreated() {
        post(newProduct("SKU-E2E-6"), "/products");

        publishOutbox();

        var payload = receiveSingle(MessageBus.STOREFRONT_QUEUE, PRODUCT_CHANGED);
        assertThat(payload.path("categoryId").asString()).isEqualTo(categoryId.toString());
    }

    @Test
    void patchOrder_shouldDeliverOrderAcceptedToReport_whenAccepted() {
        var order = insertPendingOrder("SF-E2E-1");

        patch(Map.of("status", "ACCEPTED"), "/orders/{id}", order.orderId());
        publishOutbox();

        var payload = receiveSingle(MessageBus.REPORT_QUEUE, ORDER_ACCEPTED);
        assertThat(payload.path("orderId").asString()).isEqualTo(order.orderId().toString());
        assertThat(payload.path("sourceOrderId").asString()).isEqualTo("SF-E2E-1");
        assertThat(payload.path("clientId").asString()).isEqualTo(order.clientId().toString());
        assertThat(payload.path("currency").asString()).isEqualTo("KZT");
        assertThat(payload.path("lines"))
                .singleElement()
                .satisfies(line -> {
                    assertThat(line.path("productId").asString()).isEqualTo(order.productId().toString());
                    assertThat(line.path("unitName").asString()).isEqualTo("box");
                    assertThat(line.path("coefficient").asString()).isEqualTo("12");
                    assertThat(line.path("quantity").asString()).isEqualTo("2");
                    assertThat(line.path("unitPrice").asString()).isEqualTo("10200.00");
                });
    }

    @Test
    void patchOrder_shouldDeliverOrderAcceptedToEveryConsumer_whenAccepted() {
        var order = insertPendingOrder("SF-E2E-2");

        patch(Map.of("status", "ACCEPTED"), "/orders/{id}", order.orderId());
        publishOutbox();

        assertThat(receiveSingle(MessageBus.STOREFRONT_QUEUE, ORDER_ACCEPTED).path("sourceOrderId").asString())
                .isEqualTo("SF-E2E-2");
        assertThat(receiveSingle(MessageBus.NOTIFICATION_QUEUE, ORDER_ACCEPTED).path("sourceOrderId").asString())
                .isEqualTo("SF-E2E-2");
    }

    @Test
    void patchOrder_shouldDeliverOrderRejectedToNotification_whenRejected() {
        var order = insertPendingOrder("SF-E2E-3");

        patch(Map.of("status", "REJECTED", "reason", "Out of delivery area"), "/orders/{id}", order.orderId());
        publishOutbox();

        var payload = receiveSingle(MessageBus.NOTIFICATION_QUEUE, ORDER_REJECTED);
        assertThat(payload.path("orderId").asString()).isEqualTo(order.orderId().toString());
        assertThat(payload.path("sourceOrderId").asString()).isEqualTo("SF-E2E-3");
        assertThat(payload.path("clientId").asString()).isEqualTo(order.clientId().toString());
        assertThat(payload.path("reason").asString()).isEqualTo("Out of delivery area");
    }

    @Test
    void patchOrder_shouldDeliverOrderRejectedToStorefront_whenRejected() {
        var order = insertPendingOrder("SF-E2E-4");

        patch(Map.of("status", "REJECTED"), "/orders/{id}", order.orderId());
        publishOutbox();

        var payload = receiveSingle(MessageBus.STOREFRONT_QUEUE, ORDER_REJECTED);
        assertThat(payload.path("sourceOrderId").asString()).isEqualTo("SF-E2E-4");
        assertThat(payload.has("reason")).isTrue();
        assertThat(payload.path("reason").isNull()).isTrue();
    }

    private void publishOutbox() {
        boolean hasMore;
        do {
            hasMore = publisher.publishNextBatch();
        } while (hasMore);
    }

    private JsonNode receiveSingle(String queueName, String eventType) {
        var messages = bus.receiveAll(queueName);
        assertThat(messages)
                .singleElement()
                .satisfies(message -> assertThat(eventTypeAttribute(message)).isEqualTo(eventType));
        var envelope = json(messages.getFirst().body());
        assertEnvelope(envelope, eventType);
        return envelope.path("payload");
    }

    private static String eventTypeAttribute(Message message) {
        return message.messageAttributes()
                .get(MessageBus.EVENT_TYPE_ATTRIBUTE)
                .stringValue();
    }

    private String createProductAndDiscardEvents(String externalId) {
        var result = post(newProduct(externalId), "/products");
        assertThat(result).hasStatus(HttpStatus.CREATED);
        publishOutbox();
        bus.drainAll();
        return body(result)
                .path("id")
                .asString();
    }

    private SeededOrder insertPendingOrder(String sourceOrderId) {
        var clientId = database.insertClient("CL-" + sourceOrderId, database.insertPriceType("PT-" + sourceOrderId));
        var productId = database.insertProduct("SKU-" + sourceOrderId);
        var orderId = database.insertOrder(new OrderRow(sourceOrderId, clientId, productId, "PENDING",
                ORDER_CREATED_AT));
        return new SeededOrder(orderId, clientId, productId);
    }

    private Map<String, Object> newProduct(String externalId) {
        return Map.of("externalId", externalId, "categoryId", categoryId, "name", "Sunflower oil 1 L", "baseUnitName", "bottle");
    }

    private record SeededOrder(UUID orderId, UUID clientId, UUID productId) {
    }
}
