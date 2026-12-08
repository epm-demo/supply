package com.platform.supply.service.order;

import com.platform.supply.service.exceptions.InvalidOrderDecisionException;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record OrderDecision(Outcome outcome, @Nullable String reason) {

    public enum Outcome {
        ACCEPTED,
        REJECTED
    }

    public OrderDecision {
        if (outcome == Outcome.ACCEPTED && reason != null) {
            throw new InvalidOrderDecisionException("A reason can be given only when rejecting an order");
        }
    }

    public Optional<String> rejectReason() {
        return Optional.ofNullable(reason);
    }
}
