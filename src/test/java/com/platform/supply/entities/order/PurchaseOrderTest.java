package com.platform.supply.entities.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class PurchaseOrderTest {

    private final PurchaseOrder order = new PurchaseOrder("SF-2026-000318", UUID.randomUUID());

    @Test
    void accept_shouldMarkOrderAccepted_whenPending() {
        order.accept();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.ACCEPTED);
    }

    @Test
    void reject_shouldMarkOrderRejectedWithReason_whenReasonGiven() {
        order.reject("Out of delivery area");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.REJECTED);
        assertThat(order.getRejectReason()).contains("Out of delivery area");
    }

    @Test
    void reject_shouldLeaveReasonEmpty_whenNoReasonGiven() {
        order.reject();

        assertThat(order.getRejectReason()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("decisions")
    void decide_shouldThrowAndKeepStatus_whenOrderAlreadyDecided(Consumer<PurchaseOrder> decision) {
        order.accept();

        assertThatThrownBy(() -> decision.accept(order)).isInstanceOf(OrderNotPendingException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.ACCEPTED);
    }

    private static Stream<Named<Consumer<PurchaseOrder>>> decisions() {
        return Stream.of(
                Named.of("accept", PurchaseOrder::accept),
                Named.of("reject", PurchaseOrder::reject),
                Named.of("reject with reason", decided -> decided.reject("Closed")));
    }
}
