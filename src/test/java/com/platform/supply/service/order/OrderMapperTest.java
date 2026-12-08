package com.platform.supply.service.order;

import static com.platform.supply.fixture.EntityFixtures.pendingOrder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.platform.supply.dto.OrderDecisionDto;
import com.platform.supply.dto.OrderLineDto;
import com.platform.supply.dto.OrderStatusDto;
import com.platform.supply.dto.OrderStatusUpdateRequestDto;
import com.platform.supply.entities.order.OrderStatus;
import com.platform.supply.entities.order.PurchaseOrder;
import com.platform.supply.service.exceptions.InvalidOrderDecisionException;
import com.platform.supply.service.order.OrderDecision;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OrderMapperTest {

    private static final UUID ORDER_ID = UUID.fromString("e4f7c2a9-1b3d-4e6f-8a0c-5d9b2f7e1c34");
    private static final UUID CLIENT_ID = UUID.fromString("5d2b7e64-0c1f-4a8e-b3f9-7a6c2e9d1b40");
    private static final UUID PRODUCT_ID = UUID.fromString("3c8a1f52-7d4e-4b19-a6c2-8e0f5d3b7a91");
    private static final Instant FROM = Instant.parse("2026-11-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-01T00:00:00Z");

    private final OrderMapper mapper = new OrderMapper();

    private PurchaseOrder order;

    @BeforeEach
    void setUp() {
        order = pendingOrder(ORDER_ID, CLIENT_ID, PRODUCT_ID);
    }

    @Test
    void toFilter_shouldLeaveStatusUnset_whenStatusOmitted() {
        var filter = mapper.toFilter(null, FROM, TO);

        assertThat(filter.status()).isNull();
        assertThat(filter.createdFrom()).isEqualTo(FROM);
        assertThat(filter.createdBefore()).isEqualTo(TO);
    }

    @Test
    void toFilter_shouldMapStatus_whenStatusGiven() {
        var filter = mapper.toFilter(OrderStatusDto.REJECTED, null, null);

        assertThat(filter.status()).isEqualTo(OrderStatus.REJECTED);
    }

    @Test
    void toDecision_shouldCarryReason_whenRejectedWithReason() {
        var request = new OrderStatusUpdateRequestDto(OrderDecisionDto.REJECTED).reason("Out of season");

        var decision = mapper.toDecision(request);

        assertThat(decision.outcome()).isEqualTo(OrderDecision.Outcome.REJECTED);
        assertThat(decision.reason()).isEqualTo("Out of season");
    }

    @Test
    void toDecision_shouldThrowInvalidDecision_whenAcceptedWithReason() {
        var request = new OrderStatusUpdateRequestDto(OrderDecisionDto.ACCEPTED).reason("Looks fine");

        assertThatThrownBy(() -> mapper.toDecision(request)).isInstanceOf(InvalidOrderDecisionException.class);
    }

    @Test
    void toDto_shouldFormatLineDecimals_whenOrderHasLines() {
        var dto = mapper.toDto(order);

        assertThat(dto.getLines())
                .singleElement()
                .satisfies(line -> {
                    assertThat(line.getCoefficient()).isEqualTo("12");
                    assertThat(line.getQuantity()).isEqualTo("2");
                    assertThat(line.getUnitPrice()).isEqualTo("10200.00");
                });
    }

    @Test
    void toDto_shouldOmitRejectReason_whenOrderPending() {
        var dto = mapper.toDto(order);

        assertThat(dto.getStatus()).isEqualTo(OrderStatusDto.PENDING);
        assertThat(dto.getRejectReason()).isNull();
    }

    @Test
    void toDto_shouldIncludeRejectReason_whenOrderRejectedWithReason() {
        order.reject("Out of season");

        var dto = mapper.toDto(order);

        assertThat(dto.getStatus()).isEqualTo(OrderStatusDto.REJECTED);
        assertThat(dto.getRejectReason()).isEqualTo("Out of season");
    }

    @Test
    void toDto_shouldCopyLineProductAndUnit_whenOrderHasLines() {
        var dto = mapper.toDto(order);

        assertThat(dto.getLines())
                .extracting(OrderLineDto::getProductId, OrderLineDto::getUnitName)
                .containsExactly(tuple(PRODUCT_ID, "box"));
    }
}
