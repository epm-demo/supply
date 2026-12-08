package com.platform.supply.service.payload;

import com.platform.supply.entities.order.PurchaseOrder;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record OrderRejectedPayload(
        @Nullable UUID orderId,
        String sourceOrderId,
        UUID clientId,
        @Nullable String reason) {

    public static final String EVENT_TYPE = "OrderRejected";

    public static OrderRejectedPayload from(PurchaseOrder order) {
        return new OrderRejectedPayload(
                order.getId(),
                order.getSourceOrderId(),
                order.getClientId(),
                order.getRejectReason().orElse(null));
    }

    public static OrderRejectedPayload forUnstoredOrder(String sourceOrderId, UUID clientId, String reason) {
        return new OrderRejectedPayload(null, sourceOrderId, clientId, reason);
    }
}
