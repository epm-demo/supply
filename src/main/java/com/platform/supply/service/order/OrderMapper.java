package com.platform.supply.service.order;

import com.platform.supply.dto.OrderDto;
import com.platform.supply.dto.OrderLineDto;
import com.platform.supply.dto.OrderStatusDto;
import com.platform.supply.dto.OrderStatusUpdateRequestDto;
import com.platform.supply.entities.order.OrderLine;
import com.platform.supply.entities.order.OrderStatus;
import com.platform.supply.entities.order.PurchaseOrder;
import com.platform.supply.service.format.DecimalStrings;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class OrderMapper {

    public OrderFilter toFilter(@Nullable OrderStatusDto status, @Nullable Instant from, @Nullable Instant to) {
        var domainStatus = Optional.ofNullable(status)
                .map(dto -> OrderStatus.valueOf(dto.name()))
                .orElse(null);
        return new OrderFilter(domainStatus, from, to);
    }

    public OrderDecision toDecision(OrderStatusUpdateRequestDto request) {
        return new OrderDecision(OrderDecision.Outcome.valueOf(request.getStatus().name()), request.getReason());
    }

    public OrderDto toDto(PurchaseOrder order) {
        return new OrderDto(
                order.getId(),
                order.getSourceOrderId(),
                order.getClientId(),
                OrderStatusDto.valueOf(order.getStatus().name()),
                order.getCurrency(),
                order.getLines()
                        .stream()
                        .map(this::toDto)
                        .toList(),
                order.getCreatedAt(),
                order.getUpdatedAt())
                .rejectReason(order.getRejectReason().orElse(null));
    }

    private OrderLineDto toDto(OrderLine line) {
        return new OrderLineDto(
                line.getId(),
                line.getProductId(),
                line.getUnitName(),
                DecimalStrings.measure(line.getCoefficient()),
                DecimalStrings.measure(line.getQuantity()),
                DecimalStrings.money(line.getUnitPrice()));
    }
}
