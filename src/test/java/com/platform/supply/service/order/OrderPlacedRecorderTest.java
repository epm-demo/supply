package com.platform.supply.service.order;

import static com.platform.supply.fixture.EntityFixtures.persistedProduct;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.platform.supply.entities.order.OrderLine;
import com.platform.supply.entities.order.OrderStatus;
import com.platform.supply.entities.order.PurchaseOrder;
import com.platform.supply.entities.product.Product;
import com.platform.supply.repositories.ClientRepository;
import com.platform.supply.repositories.ProductRepository;
import com.platform.supply.repositories.PurchaseOrderRepository;
import com.platform.supply.service.outbox.OutboxWriter;
import com.platform.supply.service.payload.OrderPlacedPayload;
import com.platform.supply.service.payload.OrderRejectedPayload;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderPlacedRecorderTest {

    private static final String SOURCE_ORDER_ID = "SF-2026-000318";
    private static final UUID CLIENT_ID = UUID.fromString("5d2b7e64-0c1f-4a8e-b3f9-7a6c2e9d1b40");
    private static final UUID OIL_ID = UUID.fromString("3c8a1f52-7d4e-4b19-a6c2-8e0f5d3b7a91");
    private static final UUID FLOUR_ID = UUID.fromString("7e2d4c18-9a3b-4f60-b1e5-2c8d6a0f4b73");
    private static final OrderPlacedPayload.Line OIL_LINE = new OrderPlacedPayload.Line(OIL_ID, "box",
            new BigDecimal("12"), new BigDecimal("2"), new BigDecimal("10200.00"));
    private static final OrderPlacedPayload.Line FLOUR_LINE = new OrderPlacedPayload.Line(FLOUR_ID, "sack",
            new BigDecimal("1"), new BigDecimal("0.5"), new BigDecimal("4500.00"));
    private static final OrderPlacedPayload ORDER =
            new OrderPlacedPayload(SOURCE_ORDER_ID, CLIENT_ID, "KZT", List.of(OIL_LINE, FLOUR_LINE));

    @Mock
    private PurchaseOrderRepository orderRepository;

    @Mock
    private ClientRepository clientRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private OutboxWriter outboxWriter;

    @InjectMocks
    private OrderPlacedRecorder recorder;

    @Captor
    private ArgumentCaptor<PurchaseOrder> orderCaptor;

    @Captor
    private ArgumentCaptor<Object> payloadCaptor;

    @Test
    void record_shouldStorePendingOrder_whenClientAndProductsKnown() {
        givenKnownReferences(OIL_ID, FLOUR_ID);

        recorder.record(ORDER);

        var stored = storedOrder();
        assertThat(stored.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(stored.getSourceOrderId()).isEqualTo(SOURCE_ORDER_ID);
        assertThat(stored.getClientId()).isEqualTo(CLIENT_ID);
        assertThat(stored.getCurrency()).isEqualTo("KZT");
    }

    @Test
    void record_shouldStoreLinesExactlyAsSent_whenClientAndProductsKnown() {
        givenKnownReferences(OIL_ID, FLOUR_ID);

        recorder.record(ORDER);

        assertThat(storedOrder().getLines())
                .extracting(OrderLine::getProductId, OrderLine::getUnitName, OrderLine::getCoefficient,
                        OrderLine::getQuantity, OrderLine::getUnitPrice)
                .containsExactly(
                        tuple(OIL_ID, "box", new BigDecimal("12"), new BigDecimal("2"), new BigDecimal("10200.00")),
                        tuple(FLOUR_ID, "sack", new BigDecimal("1"), new BigDecimal("0.5"),
                                new BigDecimal("4500.00")));
    }

    @Test
    void record_shouldNotPublishEvent_whenOrderStored() {
        givenKnownReferences(OIL_ID, FLOUR_ID);

        recorder.record(ORDER);

        verifyNoInteractions(outboxWriter);
    }

    @Test
    void record_shouldIgnoreOrder_whenSourceOrderIdAlreadyStored() {
        when(orderRepository.existsBySourceOrderId(SOURCE_ORDER_ID)).thenReturn(true);

        recorder.record(ORDER);

        verify(orderRepository, never()).saveAndFlush(any());
        verifyNoInteractions(clientRepository, productRepository, outboxWriter);
    }

    @Test
    void record_shouldStoreNothing_whenClientUnknown() {
        when(orderRepository.existsBySourceOrderId(SOURCE_ORDER_ID)).thenReturn(false);
        when(clientRepository.existsById(CLIENT_ID)).thenReturn(false);

        recorder.record(ORDER);

        verify(orderRepository, never()).saveAndFlush(any());
    }

    @Test
    void record_shouldAppendOrderRejectedNamingClient_whenClientUnknown() {
        when(orderRepository.existsBySourceOrderId(SOURCE_ORDER_ID)).thenReturn(false);
        when(clientRepository.existsById(CLIENT_ID)).thenReturn(false);

        recorder.record(ORDER);

        assertThat(rejectedPayload()).isEqualTo(
                new OrderRejectedPayload(null, SOURCE_ORDER_ID, CLIENT_ID, "Unknown client " + CLIENT_ID));
    }

    @Test
    void record_shouldStoreNothing_whenProductUnknown() {
        givenKnownReferences(OIL_ID);

        recorder.record(ORDER);

        verify(orderRepository, never()).saveAndFlush(any());
    }

    @Test
    void record_shouldAppendOrderRejectedNamingProduct_whenProductUnknown() {
        givenKnownReferences(OIL_ID);

        recorder.record(ORDER);

        assertThat(rejectedPayload()).isEqualTo(
                new OrderRejectedPayload(null, SOURCE_ORDER_ID, CLIENT_ID, "Unknown product " + FLOUR_ID));
    }

    private void givenKnownReferences(UUID... knownProductIds) {
        when(orderRepository.existsBySourceOrderId(SOURCE_ORDER_ID)).thenReturn(false);
        when(clientRepository.existsById(CLIENT_ID)).thenReturn(true);
        List<Product> known = Arrays.stream(knownProductIds)
                .map(id -> persistedProduct(id, UUID.randomUUID(), 1L))
                .toList();
        when(productRepository.findAllById(any())).thenReturn(known);
    }

    private PurchaseOrder storedOrder() {
        verify(orderRepository).saveAndFlush(orderCaptor.capture());
        return orderCaptor.getValue();
    }

    private Object rejectedPayload() {
        verify(outboxWriter).append(eq(OrderRejectedPayload.EVENT_TYPE), any(UUID.class), payloadCaptor.capture());
        return payloadCaptor.getValue();
    }
}
