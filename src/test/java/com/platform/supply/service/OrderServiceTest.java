package com.platform.supply.service;

import static com.platform.supply.fixture.EntityFixtures.CURRENCY;
import static com.platform.supply.fixture.EntityFixtures.SOURCE_ORDER_ID;
import static com.platform.supply.fixture.EntityFixtures.pendingOrder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.platform.supply.domain.OrderStatus;
import com.platform.supply.domain.PurchaseOrder;
import com.platform.supply.domain.PurchaseOrderRepository;
import com.platform.supply.service.outbox.OutboxWriter;
import com.platform.supply.service.OrderDecision.Outcome;
import com.platform.supply.service.payload.OrderAcceptedPayload;
import com.platform.supply.service.payload.OrderRejectedPayload;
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
import org.springframework.data.jpa.domain.Specification;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final UUID ORDER_ID = UUID.fromString("e4f7c2a9-1b3d-4e6f-8a0c-5d9b2f7e1c34");
    private static final UUID CLIENT_ID = UUID.fromString("5d2b7e64-0c1f-4a8e-b3f9-7a6c2e9d1b40");
    private static final UUID PRODUCT_ID = UUID.fromString("3c8a1f52-7d4e-4b19-a6c2-8e0f5d3b7a91");
    private static final Function<PurchaseOrder, PurchaseOrder> IDENTITY_VIEW = Function.identity();
    private static final OrderDecision ACCEPT = new OrderDecision(Outcome.ACCEPTED, null);

    @Mock
    private PurchaseOrderRepository orderRepository;

    @Mock
    private OutboxWriter outboxWriter;

    @InjectMocks
    private OrderService orderService;

    @Captor
    private ArgumentCaptor<Object> payloadCaptor;

    private PurchaseOrder order;

    @BeforeEach
    void setUp() {
        order = pendingOrder(ORDER_ID, CLIENT_ID, PRODUCT_ID);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listOrders_shouldReturnViewsSortedByCreationTime_whenOrdersMatch() {
        when(orderRepository.findAll(any(Specification.class), eq(Sort.by("createdAt")))).thenReturn(List.of(order));

        var ids = orderService.listOrders(new OrderFilter(OrderStatus.PENDING, null, null), PurchaseOrder::getId);

        assertThat(ids).containsExactly(ORDER_ID);
    }

    @Test
    void getOrder_shouldReturnView_whenOrderExists() {
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.of(order));

        var sourceOrderId = orderService.getOrder(ORDER_ID, PurchaseOrder::getSourceOrderId);

        assertThat(sourceOrderId).isEqualTo(SOURCE_ORDER_ID);
    }

    @Test
    void getOrder_shouldThrowNotFound_whenOrderMissing() {
        when(orderRepository.findById(ORDER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getOrder(ORDER_ID, IDENTITY_VIEW))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(ORDER_ID.toString());
    }

    @Test
    void decideOrder_shouldThrowNotFound_whenOrderMissing() {
        when(orderRepository.findForUpdateById(ORDER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.decideOrder(ORDER_ID, ACCEPT, IDENTITY_VIEW))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void decideOrder_shouldThrowConflict_whenOrderAlreadyAccepted() {
        order.accept();
        givenLockedOrder();

        assertThatThrownBy(() -> orderService.decideOrder(ORDER_ID, rejectWith("late"), IDENTITY_VIEW))
                .isInstanceOf(ResourceConflictException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.ACCEPTED);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void decideOrder_shouldThrowConflict_whenOrderAlreadyRejected() {
        order.reject("Out of season");
        givenLockedOrder();

        assertThatThrownBy(() -> orderService.decideOrder(ORDER_ID, ACCEPT, IDENTITY_VIEW))
                .isInstanceOf(ResourceConflictException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.REJECTED);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void decideOrder_shouldSetStatusAccepted_whenPendingOrderAccepted() {
        givenLockedOrder();

        var decided = orderService.decideOrder(ORDER_ID, ACCEPT, IDENTITY_VIEW);

        assertThat(decided.getStatus()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(decided.getRejectReason()).isEmpty();
    }

    @Test
    void decideOrder_shouldAppendOrderAcceptedMatchingContract_whenPendingOrderAccepted() {
        givenLockedOrder();

        orderService.decideOrder(ORDER_ID, ACCEPT, IDENTITY_VIEW);

        verify(outboxWriter).append(eq(OrderAcceptedPayload.EVENT_TYPE), eq(ORDER_ID), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue()).isEqualTo(new OrderAcceptedPayload(ORDER_ID, SOURCE_ORDER_ID, CLIENT_ID,
                CURRENCY, List.of(new OrderAcceptedPayload.Line(PRODUCT_ID, "box", "12", "2", "10200.00"))));
    }

    @Test
    void decideOrder_shouldStoreReason_whenPendingOrderRejectedWithReason() {
        givenLockedOrder();

        var decided = orderService.decideOrder(ORDER_ID, rejectWith("Out of season"), IDENTITY_VIEW);

        assertThat(decided.getStatus()).isEqualTo(OrderStatus.REJECTED);
        assertThat(decided.getRejectReason()).contains("Out of season");
    }

    @Test
    void decideOrder_shouldAppendOrderRejectedWithReason_whenPendingOrderRejectedWithReason() {
        givenLockedOrder();

        orderService.decideOrder(ORDER_ID, rejectWith("Out of season"), IDENTITY_VIEW);

        verify(outboxWriter).append(eq(OrderRejectedPayload.EVENT_TYPE), eq(ORDER_ID), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue())
                .isEqualTo(new OrderRejectedPayload(ORDER_ID, SOURCE_ORDER_ID, CLIENT_ID, "Out of season"));
    }

    @Test
    void decideOrder_shouldAppendOrderRejectedWithNullReason_whenPendingOrderRejectedWithoutReason() {
        givenLockedOrder();

        var decided = orderService.decideOrder(ORDER_ID, rejectWith(null), IDENTITY_VIEW);

        assertThat(decided.getStatus()).isEqualTo(OrderStatus.REJECTED);
        verify(outboxWriter).append(eq(OrderRejectedPayload.EVENT_TYPE), eq(ORDER_ID), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue())
                .isEqualTo(new OrderRejectedPayload(ORDER_ID, SOURCE_ORDER_ID, CLIENT_ID, null));
    }

    @Test
    void decideOrder_shouldReturnViewOfDecidedOrder_whenDecisionApplied() {
        givenLockedOrder();

        var status = orderService.decideOrder(ORDER_ID, ACCEPT, PurchaseOrder::getStatus);

        assertThat(status).isEqualTo(OrderStatus.ACCEPTED);
    }

    private void givenLockedOrder() {
        when(orderRepository.findForUpdateById(ORDER_ID)).thenReturn(Optional.of(order));
    }

    private static OrderDecision rejectWith(String reason) {
        return new OrderDecision(Outcome.REJECTED, reason);
    }
}
