package com.platform.supply.api;

import com.platform.supply.api.model.OrderDto;
import com.platform.supply.api.model.OrderLineDto;
import com.platform.supply.api.model.OrderStatusDto;
import com.platform.supply.api.model.OrderStatusUpdateRequestDto;
import com.platform.supply.domain.OrderLine;
import com.platform.supply.domain.OrderStatus;
import com.platform.supply.domain.PurchaseOrder;
import com.platform.supply.service.DecimalStrings;
import com.platform.supply.service.OrderDecision;
import com.platform.supply.service.OrderFilter;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
class OrderMapper {

    OrderFilter toFilter(@Nullable OrderStatusDto status, @Nullable Instant from, @Nullable Instant to) {
        var domainStatus = Optional.ofNullable(status).map(dto -> OrderStatus.valueOf(dto.name())).orElse(null);
        return new OrderFilter(domainStatus, from, to);
    }

    OrderDecision toDecision(OrderStatusUpdateRequestDto request) {
        return new OrderDecision(OrderDecision.Outcome.valueOf(request.getStatus().name()), request.getReason());
    }

    OrderDto toDto(PurchaseOrder order) {
        return new OrderDto(
                order.getId(),
                order.getSourceOrderId(),
                order.getClientId(),
                OrderStatusDto.valueOf(order.getStatus().name()),
                order.getCurrency(),
                order.getLines().stream().map(this::toDto).toList(),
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
