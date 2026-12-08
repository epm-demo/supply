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
import software.amazon.awssdk.services.sqs.model.Message;
import tools.jackson.databind.JsonNode;

class EventPublicationIT extends IntegrationTest {

    private static final Instant ORDER_CREATED_AT = Instant.parse("2026-11-10T08:00:00Z");

    @Autowired
    private OutboxPublisher publisher;

    @Test
    void createProduct_shouldDeliverProductChangedToStorefront_whenProductCreated() {
        var productId = body(post(Map.of("externalId", "SKU-E2E-1", "categoryId", categoryId, "name", "Oil",
                "baseUnitName", "bottle"), "/products"))
                .path("id")
                .asString();

        publishOutbox();

        var payload = receiveSingle(MessageBus.STOREFRONT_QUEUE, "ProductChanged");
        assertThat(payload.path("productId").asString()).isEqualTo(productId);
    }

    @Test
    void createClient_shouldDeliverClientChangedToStorefront_whenClientCreated() {
        var priceTypeId = database.insertPriceType("PT-RETAIL");
        var clientId = body(post(Map.of("externalId", "CL-E2E-1", "name", "Corner shop", "email", "e2e@example.com",
                "address", "1 Market street", "priceTypeId", priceTypeId.toString()), "/clients"))
                .path("id")
                .asString();

        publishOutbox();

        var payload = receiveSingle(MessageBus.STOREFRONT_QUEUE, "ClientChanged");
        assertThat(payload.path("clientId").asString()).isEqualTo(clientId);
    }

    @Test
    void patchOrder_shouldDeliverOrderAcceptedToEverySubscriber_whenAccepted() {
        var orderId = insertPendingOrder("SF-E2E-1");

        patch(Map.of("status", "ACCEPTED"), "/orders/{id}", orderId);
        publishOutbox();

        assertThat(receiveSingle(MessageBus.STOREFRONT_QUEUE, "OrderAccepted").path("orderId").asString())
                .isEqualTo(orderId.toString());
        assertThat(receiveSingle(MessageBus.NOTIFICATION_QUEUE, "OrderAccepted").path("orderId").asString())
                .isEqualTo(orderId.toString());
        assertThat(receiveSingle(MessageBus.REPORT_QUEUE, "OrderAccepted").path("orderId").asString())
                .isEqualTo(orderId.toString());
    }

    @Test
    void patchOrder_shouldDeliverOrderRejectedToEverySubscriber_whenRejected() {
        var orderId = insertPendingOrder("SF-E2E-2");

        patch(Map.of("status", "REJECTED", "reason", "Out of delivery area"), "/orders/{id}", orderId);
        publishOutbox();

        assertThat(receiveSingle(MessageBus.STOREFRONT_QUEUE, "OrderRejected").path("orderId").asString())
                .isEqualTo(orderId.toString());
        assertThat(receiveSingle(MessageBus.NOTIFICATION_QUEUE, "OrderRejected").path("orderId").asString())
                .isEqualTo(orderId.toString());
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

    private UUID insertPendingOrder(String sourceOrderId) {
        var clientId = database.insertClient("CL-" + sourceOrderId, database.insertPriceType("PT-" + sourceOrderId));
        var productId = database.insertProduct("SKU-" + sourceOrderId);
        return database.insertOrder(new OrderRow(sourceOrderId, clientId, productId, "PENDING", ORDER_CREATED_AT));
    }
}
