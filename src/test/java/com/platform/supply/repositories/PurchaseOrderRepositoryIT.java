package com.platform.supply.repositories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.platform.supply.dto.OrderDto;
import com.platform.supply.dto.OrderStatusDto;
import com.platform.supply.entities.order.OrderStatus;
import com.platform.supply.entities.order.PurchaseOrder;
import com.platform.supply.repositories.PurchaseOrderRepository;
import com.platform.supply.service.order.OrderService;
import com.platform.supply.support.DatabaseFixture.OrderRow;
import com.platform.supply.support.IntegrationTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

class PurchaseOrderRepositoryIT extends IntegrationTest {

    private static final Instant BASE_TIME = Instant.parse("2026-11-10T08:00:00Z");

    @Autowired
    private PurchaseOrderRepository repository;

    @Autowired
    private OrderService orderService;

    private UUID clientId;
    private UUID productId;

    @BeforeEach
    void seedReferences() {
        clientId = database.insertClient("CL-300", database.insertPriceType("PT-RETAIL"));
        productId = database.insertProduct("SKU-300");
    }

    @Test
    void saveAndFlush_shouldRejectOrder_whenSourceOrderIdAlreadyStored() {
        repository.saveAndFlush(newOrder("SF-300"));

        assertThatThrownBy(() -> repository.saveAndFlush(newOrder("SF-300")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void saveAndFlush_shouldStoreOrderWithLines_whenSourceOrderIdNew() {
        var saved = repository.saveAndFlush(newOrder("SF-301"));

        assertThat(repository.existsBySourceOrderId("SF-301")).isTrue();
        assertThat(database.countRows("order_line")).isEqualTo(1);
        assertThat(saved.getStatus()).isEqualTo(OrderStatus.PENDING);
    }

    @Test
    void existsBySourceOrderId_shouldReturnFalse_whenSourceOrderUnknown() {
        insertOrder("SF-302", "PENDING", BASE_TIME);

        assertThat(repository.existsBySourceOrderId("SF-999")).isFalse();
    }

    @Test
    void listOrders_shouldReturnAllOrdersByCreationTime_whenFilterEmpty() {
        insertOrder("SF-311", "ACCEPTED", BASE_TIME.plusSeconds(10));
        insertOrder("SF-310", "PENDING", BASE_TIME);

        var orders = listSourceOrderIds(null, null, null);

        assertThat(orders).containsExactly("SF-310", "SF-311");
    }

    @Test
    void listOrders_shouldReturnOnlyMatchingStatus_whenStatusGiven() {
        insertOrder("SF-320", "PENDING", BASE_TIME);
        insertOrder("SF-321", "ACCEPTED", BASE_TIME);
        insertOrder("SF-322", "REJECTED", BASE_TIME);

        var orders = listSourceOrderIds(OrderStatusDto.ACCEPTED, null, null);

        assertThat(orders).containsExactly("SF-321");
    }

    @Test
    void listOrders_shouldIncludeFromAndExcludeTo_whenRangeGiven() {
        insertOrder("SF-330", "PENDING", BASE_TIME.minusMillis(1));
        insertOrder("SF-331", "PENDING", BASE_TIME);
        insertOrder("SF-332", "PENDING", BASE_TIME.plusSeconds(59));
        insertOrder("SF-333", "PENDING", BASE_TIME.plusSeconds(60));

        var orders = listSourceOrderIds(null, BASE_TIME, BASE_TIME.plusSeconds(60));

        assertThat(orders).containsExactly("SF-331", "SF-332");
    }

    @Test
    void listOrders_shouldCombineStatusAndRange_whenBothGiven() {
        insertOrder("SF-340", "PENDING", BASE_TIME);
        insertOrder("SF-341", "ACCEPTED", BASE_TIME);
        insertOrder("SF-342", "PENDING", BASE_TIME.minusSeconds(60));

        var orders = listSourceOrderIds(OrderStatusDto.PENDING, BASE_TIME, null);

        assertThat(orders).containsExactly("SF-340");
    }

    private List<String> listSourceOrderIds(@Nullable OrderStatusDto status, @Nullable Instant from,
            @Nullable Instant to) {
        return orderService.listOrders(status, from, to)
                .stream()
                .map(OrderDto::getSourceOrderId)
                .toList();
    }

    private void insertOrder(String sourceOrderId, String status, Instant createdAt) {
        database.insertOrder(new OrderRow(sourceOrderId, clientId, productId, status, createdAt));
    }

    private PurchaseOrder newOrder(String sourceOrderId) {
        var order = new PurchaseOrder(sourceOrderId, clientId, "KZT");
        order.addLine(productId, "box", new BigDecimal("12"), new BigDecimal("2"), new BigDecimal("10200.00"));
        return order;
    }
}
