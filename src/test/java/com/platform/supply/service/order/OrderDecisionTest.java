package com.platform.supply.service.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.platform.supply.service.exceptions.InvalidOrderDecisionException;
import com.platform.supply.service.order.OrderDecision.Outcome;
import org.junit.jupiter.api.Test;

class OrderDecisionTest {

    @Test
    void constructor_shouldThrowInvalidDecision_whenAcceptedWithReason() {
        assertThatThrownBy(() -> new OrderDecision(Outcome.ACCEPTED, "Looks fine"))
                .isInstanceOf(InvalidOrderDecisionException.class);
    }

    @Test
    void rejectReason_shouldBeEmpty_whenAcceptedWithoutReason() {
        var decision = new OrderDecision(Outcome.ACCEPTED, null);

        assertThat(decision.rejectReason()).isEmpty();
    }

    @Test
    void rejectReason_shouldContainReason_whenRejectedWithReason() {
        var decision = new OrderDecision(Outcome.REJECTED, "Out of season");

        assertThat(decision.rejectReason()).contains("Out of season");
    }

    @Test
    void rejectReason_shouldBeEmpty_whenRejectedWithoutReason() {
        var decision = new OrderDecision(Outcome.REJECTED, null);

        assertThat(decision.rejectReason()).isEmpty();
    }
}
