package com.platform.supply.event.orderplaced;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.platform.supply.support.IntegrationTest;
import com.platform.supply.support.MessageBus;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.awaitility.core.ConditionTimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

class OrderPlacedConsumerIT extends IntegrationTest {

    private static final String ORDER_PLACED = "OrderPlaced";
    private static final String ORDER_REJECTED = "OrderRejected";
    private static final Duration UNSETTLED_OBSERVATION = Duration.ofSeconds(3);
    private static final int REDELIVERY_COUNT = 3;

    private UUID clientId;
    private UUID productId;

    @BeforeEach
    void seedReferences() {
        clientId = database.insertClient("CL-200", database.insertPriceType("PT-RETAIL"));
        productId = database.insertProduct("SKU-200");
    }

    @AfterEach
    void purgeUnsettledMessages() {
        try {
            awaitSupplyQueueDrained();
        } catch (ConditionTimeoutException e) {
            bus.purge(MessageBus.SUPPLY_QUEUE);
        }
    }

    @Test
    void consume_shouldCreatePendingOrder_whenEventValid() {
        bus.publish(ORDER_PLACED, orderPlaced("SF-2026-000318", clientId, productId));

        var order = awaitSingleOrder();

        assertThat(order.path("sourceOrderId").asString()).isEqualTo("SF-2026-000318");
        assertThat(order.path("status").asString()).isEqualTo("PENDING");
        assertThat(order.path("clientId").asString()).isEqualTo(clientId.toString());
        assertThat(order.path("lines"))
                .singleElement()
                .satisfies(line -> {
                    assertThat(line.path("productId").asString()).isEqualTo(productId.toString());
                    assertThat(line.path("unitName").asString()).isEqualTo("box");
                    assertThat(line.path("coefficient").asString()).isEqualTo("12");
                    assertThat(line.path("quantity").asString()).isEqualTo("2.5");
                    assertThat(line.path("unitPrice").asString()).isEqualTo("10200.00");
                });
    }

    @Test
    void consume_shouldCreateOneOrder_whenSameEventDeliveredTwice() {
        var event = orderPlaced("SF-2026-000319", clientId, productId);

        bus.publish(ORDER_PLACED, event);
        bus.publish(ORDER_PLACED, event);

        awaitSupplyQueueDrained();
        assertThat(database.countRows("purchase_order")).isEqualTo(1);
        assertThat(database.countRows("order_line")).isEqualTo(1);
    }

    @Test
    void consume_shouldStoreNothingAndWriteOrderRejected_whenProductUnknown() {
        bus.publish(ORDER_PLACED, orderPlaced("SF-2026-000321", clientId, UUID.randomUUID()));

        var payload = awaitSingleRejection().path("payload");

        assertThat(payload.path("sourceOrderId").asString()).isEqualTo("SF-2026-000321");
        assertThat(payload.path("orderId").isNull()).isTrue();
        assertThat(database.countRows("purchase_order")).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"client", "product"})
    void consume_shouldRejectOnce_whenSameEventWithUnknownReferenceDeliveredThreeTimes(String unknownReference) {
        var sourceOrderId = "SF-2026-000322-" + unknownReference;
        var event = "client".equals(unknownReference)
                ? orderPlaced(sourceOrderId, UUID.randomUUID(), productId)
                : orderPlaced(sourceOrderId, clientId, UUID.randomUUID());

        IntStream.range(0, REDELIVERY_COUNT)
                .forEach(delivery -> bus.publish(ORDER_PLACED, event));

        awaitSupplyQueueDrained();
        assertThat(database.outboxRows(ORDER_REJECTED))
                .singleElement()
                .satisfies(row -> assertThat(json(row.payload()).path("payload").path("sourceOrderId").asString())
                        .isEqualTo(sourceOrderId));
        assertThat(database.rejectedOrderPlacementSourceOrderIds()).containsExactly(sourceOrderId);
    }

    @ParameterizedTest
    @CsvSource({"ACCEPTED, OrderAccepted", "REJECTED, OrderRejected"})
    void patchOrder_shouldPublishSourceOrderIdFromOrderPlaced_whenSupplierDecides(String status, String eventType) {
        bus.publish(ORDER_PLACED, orderPlaced("SF-2026-000323", clientId, productId));
        var orderId = awaitSingleOrder().path("id").asString();

        patch(Map.of("status", status), "/orders/{id}", orderId);

        assertThat(database.outboxRows(eventType))
                .singleElement()
                .satisfies(row -> assertThat(json(row.payload()).path("payload").path("sourceOrderId").asString())
                        .isEqualTo("SF-2026-000323"));
    }

    @Test
    void consume_shouldLeaveMessageOnQueue_whenBodyUnreadable() {
        bus.publish(ORDER_PLACED, "not an event");

        await()
                .during(UNSETTLED_OBSERVATION)
                .atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> !bus.isDrained(MessageBus.SUPPLY_QUEUE));
        assertThat(database.countRows("purchase_order")).isZero();
    }

    private JsonNode awaitSingleOrder() {
        await()
                .atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> database.countRows("purchase_order") == 1);
        return body(get("/orders")).get(0);
    }

    private JsonNode awaitSingleRejection() {
        await()
                .atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> database.outboxRows(ORDER_REJECTED).size() == 1);
        return json(database.outboxRows(ORDER_REJECTED).getFirst().payload());
    }

    private void awaitSupplyQueueDrained() {
        await()
                .atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> bus.isDrained(MessageBus.SUPPLY_QUEUE));
    }

    private static String orderPlaced(String sourceOrderId, UUID clientId, UUID productId) {
        return """
                {"eventId":"%s","eventType":"OrderPlaced","version":1,"occurredAt":"2026-12-07T09:15:30Z",\
                "payload":{"sourceOrderId":"%s","clientId":"%s","lines":[\
                {"productId":"%s","unitName":"box","coefficient":"12","quantity":"2.5","unitPrice":"10200.00"}]}}
                """.formatted(UUID.randomUUID(), sourceOrderId, clientId, productId).strip();
    }
}
