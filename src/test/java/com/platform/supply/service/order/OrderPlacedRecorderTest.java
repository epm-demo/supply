package com.platform.supply.service.order;

import static com.platform.supply.fixture.EntityFixtures.persistedProduct;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.supply.repositories.ClientRepository;
import com.platform.supply.repositories.ProductRepository;
import com.platform.supply.repositories.PurchaseOrderRepository;
import com.platform.supply.repositories.RejectedOrderPlacementRepository;
import com.platform.supply.service.outbox.OutboxWriter;
import com.platform.supply.service.payload.OrderPlacedPayload;
import com.platform.supply.service.payload.OrderRejectedPayload;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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
    private static final OrderPlacedPayload ORDER = new OrderPlacedPayload(SOURCE_ORDER_ID, CLIENT_ID, List.of(
            new OrderPlacedPayload.Line(OIL_ID, "box", new BigDecimal("12"), new BigDecimal("2"),
                    new BigDecimal("10200.00")),
            new OrderPlacedPayload.Line(FLOUR_ID, "sack", BigDecimal.ONE, new BigDecimal("0.5"),
                    new BigDecimal("4500.00"))));

    @Mock
    private PurchaseOrderRepository orderRepository;

    @Mock
    private ClientRepository clientRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private RejectedOrderPlacementRepository rejectionRepository;

    @Mock
    private OutboxWriter outboxWriter;

    @InjectMocks
    private OrderPlacedRecorder recorder;

    @Captor
    private ArgumentCaptor<Object> payloadCaptor;

    @ParameterizedTest
    @MethodSource("unknownReferences")
    void record_shouldStoreNothingAndAppendOrderRejected_whenReferenceUnknown(boolean isClientKnown,
            String expectedReason) {
        when(orderRepository.existsBySourceOrderId(SOURCE_ORDER_ID)).thenReturn(false);
        when(clientRepository.existsById(CLIENT_ID)).thenReturn(isClientKnown);
        lenient().when(productRepository.findAllById(any()))
                .thenReturn(List.of(persistedProduct(OIL_ID, UUID.randomUUID(), 1L)));

        recorder.record(ORDER);

        verify(orderRepository, never()).saveAndFlush(any());
        verify(outboxWriter).append(eq(OrderRejectedPayload.EVENT_TYPE), payloadCaptor.capture());
        assertThat(payloadCaptor.getValue())
                .isEqualTo(new OrderRejectedPayload(null, SOURCE_ORDER_ID, CLIENT_ID, expectedReason));
    }

    private static Stream<Arguments> unknownReferences() {
        return Stream.of(
                arguments(false, "Unknown client " + CLIENT_ID),
                arguments(true, "Unknown product " + FLOUR_ID));
    }
}
