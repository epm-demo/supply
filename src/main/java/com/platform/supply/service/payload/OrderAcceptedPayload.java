package com.platform.supply.service.payload;

import com.platform.supply.domain.OrderLine;
import com.platform.supply.domain.PurchaseOrder;
import com.platform.supply.service.DecimalStrings;
import java.util.List;
import java.util.UUID;

public record OrderAcceptedPayload(
        UUID orderId,
        String sourceOrderId,
        UUID clientId,
        String currency,
        List<Line> lines) {

    public static final String EVENT_TYPE = "OrderAccepted";

    public static OrderAcceptedPayload from(PurchaseOrder order) {
        return new OrderAcceptedPayload(
                order.getId(),
                order.getSourceOrderId(),
                order.getClientId(),
                order.getCurrency(),
                order.getLines().stream().map(Line::from).toList());
    }

    public record Line(UUID productId, String unitName, String coefficient, String quantity, String unitPrice) {

        static Line from(OrderLine line) {
            return new Line(
                    line.getProductId(),
                    line.getUnitName(),
                    DecimalStrings.measure(line.getCoefficient()),
                    DecimalStrings.measure(line.getQuantity()),
                    DecimalStrings.money(line.getUnitPrice()));
        }
    }
}
