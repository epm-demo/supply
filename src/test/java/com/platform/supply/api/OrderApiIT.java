package com.platform.supply.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.support.DatabaseFixture.OrderRow;
import com.platform.supply.support.IntegrationTest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

class OrderApiIT extends IntegrationTest {

    private static final String ORDER_ACCEPTED = "OrderAccepted";
    private static final String ORDER_REJECTED = "OrderRejected";
    private static final Instant BASE_TIME = Instant.parse("2026-11-10T08:00:00Z");

    private UUID clientId;
    private UUID productId;

    @BeforeEach
    void seedReferences() {
        clientId = database.insertClient("CL-100", database.insertPriceType("PT-RETAIL"));
        productId = database.insertProduct("SKU-100");
    }

    @Test
    void patchOrder_shouldWriteOrderAcceptedToOutbox_whenPending() {
        var orderId = insertOrder("SF-1", "PENDING", BASE_TIME);

        patch(Map.of("status", "ACCEPTED"), "/orders/{id}", orderId);

        assertThat(database.outboxRows(ORDER_ACCEPTED))
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.aggregateId()).isEqualTo(orderId);
                    var envelope = json(row.payload());
                    assertEnvelope(envelope, ORDER_ACCEPTED);
                    var payload = envelope.path("payload");
                    assertThat(payload.path("orderId").asString()).isEqualTo(orderId.toString());
                    assertThat(payload.path("sourceOrderId").asString()).isEqualTo("SF-1");
                    assertThat(payload.path("clientId").asString()).isEqualTo(clientId.toString());
                    assertThat(payload.path("currency").asString()).isEqualTo("KZT");
                    assertThat(payload.path("lines"))
                            .singleElement()
                            .satisfies(this::assertSeededLine);
                });
    }

    @Test
    void patchOrder_shouldWriteOrderRejectedToOutbox_whenPending() {
        var orderId = insertOrder("SF-2", "PENDING", BASE_TIME);

        patch(Map.of("status", "REJECTED", "reason", "Out of delivery area"), "/orders/{id}", orderId);

        assertThat(database.outboxRows(ORDER_REJECTED))
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.aggregateId()).isEqualTo(orderId);
                    var envelope = json(row.payload());
                    assertEnvelope(envelope, ORDER_REJECTED);
                    var payload = envelope.path("payload");
                    assertThat(payload.path("orderId").asString()).isEqualTo(orderId.toString());
                    assertThat(payload.path("sourceOrderId").asString()).isEqualTo("SF-2");
                    assertThat(payload.path("clientId").asString()).isEqualTo(clientId.toString());
                    assertThat(payload.path("reason").asString()).isEqualTo("Out of delivery area");
                });
    }

    @Test
    void patchOrder_shouldPublishNullReason_whenRejectedWithoutReason() {
        var orderId = insertOrder("SF-3", "PENDING", BASE_TIME);

        patch(Map.of("status", "REJECTED"), "/orders/{id}", orderId);

        assertThat(database.outboxRows(ORDER_REJECTED))
                .singleElement()
                .satisfies(row -> assertThat(json(row.payload()).path("payload").path("reason").isNull()).isTrue());
    }

    @Test
    void patchOrder_shouldReturnAcceptedOrder_whenPending() {
        var orderId = insertOrder("SF-16", "PENDING", BASE_TIME);

        var result = patch(Map.of("status", "ACCEPTED"), "/orders/{id}", orderId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result).path("status").asString()).isEqualTo("ACCEPTED");
        assertThat(database.orderStatus(orderId)).isEqualTo("ACCEPTED");
    }

    @Test
    void patchOrder_shouldReturnDecidedOrder_whenPending() {
        var orderId = insertOrder("SF-4", "PENDING", BASE_TIME);

        var result = patch(Map.of("status", "REJECTED", "reason", "Closed"), "/orders/{id}", orderId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result).path("status").asString()).isEqualTo("REJECTED");
        assertThat(body(result).path("rejectReason").asString()).isEqualTo("Closed");
        assertThat(database.orderStatus(orderId)).isEqualTo("REJECTED");
    }

    @Test
    void patchOrder_shouldReturn409_whenNotPending() {
        var orderId = insertOrder("SF-5", "ACCEPTED", BASE_TIME);

        var result = patch(Map.of("status", "REJECTED"), "/orders/{id}", orderId);

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void patchOrder_shouldLeaveOrderAndOutboxUnchanged_whenNotPending() {
        var orderId = insertOrder("SF-6", "ACCEPTED", BASE_TIME);

        patch(Map.of("status", "REJECTED"), "/orders/{id}", orderId);

        assertThat(database.orderStatus(orderId)).isEqualTo("ACCEPTED");
        assertThat(database.outboxRows()).isEmpty();
    }

    @Test
    void patchOrder_shouldReturn400_whenReasonGivenWithAccepted() {
        var orderId = insertOrder("SF-7", "PENDING", BASE_TIME);

        var result = patch(Map.of("status", "ACCEPTED", "reason", "Fine"), "/orders/{id}", orderId);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void patchOrder_shouldReturn400_whenStatusIsPending() {
        var orderId = insertOrder("SF-8", "PENDING", BASE_TIME);

        var result = patch(Map.of("status", "PENDING"), "/orders/{id}", orderId);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void patchOrder_shouldReturn404_whenOrderMissing() {
        var result = patch(Map.of("status", "ACCEPTED"), "/orders/{id}", UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void getOrder_shouldReturnOrderWithLines_whenExists() {
        var orderId = insertOrder("SF-9", "PENDING", BASE_TIME);

        var result = get("/orders/{id}", orderId);

        assertThat(result).hasStatus(HttpStatus.OK);
        var order = body(result);
        assertThat(order.path("sourceOrderId").asString()).isEqualTo("SF-9");
        assertThat(order.path("status").asString()).isEqualTo("PENDING");
        assertThat(order.path("lines"))
                .singleElement()
                .satisfies(this::assertSeededLine);
    }

    @Test
    void getOrder_shouldReturn404_whenOrderMissing() {
        var result = get("/orders/{id}", UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void listOrders_shouldReturnOnlyMatchingStatus_whenStatusGiven() {
        insertOrder("SF-10", "PENDING", BASE_TIME);
        insertOrder("SF-11", "ACCEPTED", BASE_TIME);

        var orders = body(get("/orders?status={status}", "PENDING"));

        assertThat(sourceOrderIds(orders)).containsExactly("SF-10");
    }

    @Test
    void listOrders_shouldApplyInclusiveFromAndExclusiveTo_whenRangeGiven() {
        insertOrder("SF-12", "PENDING", BASE_TIME.minusSeconds(1));
        insertOrder("SF-13", "PENDING", BASE_TIME);
        insertOrder("SF-14", "PENDING", BASE_TIME.plus(1, ChronoUnit.DAYS).minusSeconds(1));
        insertOrder("SF-15", "PENDING", BASE_TIME.plus(1, ChronoUnit.DAYS));

        var orders = body(get("/orders?from={from}&to={to}", BASE_TIME, BASE_TIME.plus(1, ChronoUnit.DAYS)));

        assertThat(sourceOrderIds(orders)).containsExactly("SF-13", "SF-14");
    }

    @Test
    void listOrders_shouldReturn400_whenStatusUnknown() {
        var result = get("/orders?status={status}", "SHIPPED");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    private UUID insertOrder(String sourceOrderId, String status, Instant createdAt) {
        return database.insertOrder(new OrderRow(sourceOrderId, clientId, productId, status, createdAt));
    }

    private void assertSeededLine(JsonNode line) {
        assertThat(line.path("productId").asString()).isEqualTo(productId.toString());
        assertThat(line.path("unitName").asString()).isEqualTo("box");
        assertThat(line.path("coefficient").asString()).isEqualTo("12");
        assertThat(line.path("quantity").asString()).isEqualTo("2");
        assertThat(line.path("unitPrice").asString()).isEqualTo("10200.00");
    }

    private static List<String> sourceOrderIds(JsonNode orders) {
        return orders.valueStream()
                .map(order -> order.path("sourceOrderId").asString())
                .toList();
    }
}
