package com.platform.supply.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.support.DatabaseFixture.OrderRow;
import com.platform.supply.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

class OrderApiIT extends IntegrationTest {

    private static final Instant BASE_TIME = Instant.parse("2026-11-10T08:00:00Z");

    private UUID clientId;
    private UUID productId;

    @BeforeEach
    void seedReferences() {
        clientId = database.insertClient("CL-100", database.insertPriceType("PT-RETAIL"));
        productId = database.insertProduct("SKU-100");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "ACCEPTED, null, OrderAccepted",
            "REJECTED, Out of delivery area, OrderRejected",
            "REJECTED, null, OrderRejected"
    })
    void patchOrder_shouldStoreDecisionAndWriteEvent_whenOrderPending(String status, String reason,
            String eventType) {
        var orderId = insertOrder("SF-1", "PENDING", BASE_TIME);

        var result = patch(decision(status, reason), "/orders/{id}", orderId);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(body(result).path("status").asString()).isEqualTo(status);
        assertThat(body(result).path("rejectReason").asString(null)).isEqualTo(reason);
        assertThat(database.orderStatus(orderId)).isEqualTo(status);
        assertThat(database.outboxRows())
                .singleElement()
                .satisfies(row -> assertThat(row.eventType()).isEqualTo(eventType));
    }

    @Test
    void patchOrder_shouldReturn409AndChangeNothing_whenOrderNotPending() {
        var orderId = insertOrder("SF-2", "ACCEPTED", BASE_TIME);

        var result = patch(decision("REJECTED", null), "/orders/{id}", orderId);

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(database.orderStatus(orderId)).isEqualTo("ACCEPTED");
        assertThat(database.outboxRows()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "ACCEPTED, Looks fine",
            "PENDING, null",
            "SHIPPED, null",
            "null, null"
    })
    void patchOrder_shouldReturn400_whenDecisionInvalid(String status, String reason) {
        var orderId = insertOrder("SF-3", "PENDING", BASE_TIME);

        var result = patch(decision(status, reason), "/orders/{id}", orderId);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void patchOrder_shouldReturn404_whenOrderMissing() {
        var result = patch(decision("ACCEPTED", null), "/orders/{id}", UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void getOrder_shouldReturnOrderWithDecimalStringLines_whenExists() {
        var orderId = insertOrder("SF-4", "PENDING", BASE_TIME);

        var result = get("/orders/{id}", orderId);

        assertThat(result).hasStatus(HttpStatus.OK);
        var order = body(result);
        assertThat(order.path("sourceOrderId").asString()).isEqualTo("SF-4");
        assertThat(order.path("status").asString()).isEqualTo("PENDING");
        assertThat(order.path("lines"))
                .singleElement()
                .satisfies(line -> {
                    assertThat(line.path("productId").asString()).isEqualTo(productId.toString());
                    assertThat(line.path("unitName").asString()).isEqualTo("box");
                    assertThat(line.path("coefficient").asString()).isEqualTo("12");
                    assertThat(line.path("quantity").asString()).isEqualTo("2");
                    assertThat(line.path("unitPrice").asString()).isEqualTo("10200.00");
                });
    }

    @Test
    void getOrder_shouldReturn404_whenOrderMissing() {
        var result = get("/orders/{id}", UUID.randomUUID());

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "''                                                         | SF-10 SF-11 SF-12 SF-13 SF-14",
            "?status=PENDING                                            | SF-10 SF-12 SF-14",
            "?from=2026-11-10T08:00:00Z&to=2026-11-11T08:00:00Z         | SF-11 SF-12 SF-13",
            "?status=PENDING&from=2026-11-10T08:00:00Z                  | SF-12 SF-14"
    })
    void listOrders_shouldReturnMatchingOrdersByCreationTime_whenFilterGiven(String query, String expected) {
        insertOrder("SF-14", "PENDING", BASE_TIME.plus(Duration.ofDays(1)));
        insertOrder("SF-13", "REJECTED", BASE_TIME.plus(Duration.ofDays(1)).minusMillis(1));
        insertOrder("SF-12", "PENDING", BASE_TIME.plus(Duration.ofHours(1)));
        insertOrder("SF-11", "ACCEPTED", BASE_TIME);
        insertOrder("SF-10", "PENDING", BASE_TIME.minusMillis(1));

        var orders = body(get("/orders" + query));

        assertThat(orders.valueStream().map(order -> order.path("sourceOrderId").asString()))
                .containsExactlyElementsOf(Arrays.asList(expected.split(" ")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?status=SHIPPED", "?from=yesterday"})
    void listOrders_shouldReturn400_whenFilterMalformed(String query) {
        var result = get("/orders" + query);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    private UUID insertOrder(String sourceOrderId, String status, Instant createdAt) {
        return database.insertOrder(new OrderRow(sourceOrderId, clientId, productId, status, createdAt));
    }

    private static Map<String, Object> decision(String status, String reason) {
        var body = new HashMap<String, Object>();
        body.put("status", status);
        body.put("reason", reason);
        return body;
    }
}
