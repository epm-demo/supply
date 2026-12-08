package com.platform.supply.service.order;

import com.platform.supply.dto.OrderDto;
import com.platform.supply.dto.OrderStatusDto;
import com.platform.supply.dto.OrderStatusUpdateRequestDto;
import com.platform.supply.entities.order.PurchaseOrder;
import com.platform.supply.logging.LogEvent;
import com.platform.supply.repositories.PurchaseOrderRepository;
import com.platform.supply.service.exceptions.ResourceNotFoundException;
import com.platform.supply.service.outbox.OutboxWriter;
import com.platform.supply.service.payload.OrderAcceptedPayload;
import com.platform.supply.service.payload.OrderRejectedPayload;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private static final String ORDER = "Order";

    private final PurchaseOrderRepository orderRepository;
    private final OutboxWriter outboxWriter;
    private final OrderMapper orderMapper;

    @Transactional(readOnly = true)
    public List<OrderDto> listOrders(@Nullable OrderStatusDto status, @Nullable Instant from, @Nullable Instant to) {
        var filter = orderMapper.toFilter(status, from, to);
        return orderRepository.findAll(filter.toSpecification(), Sort.by("createdAt"))
                .stream()
                .map(orderMapper::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public OrderDto getOrder(UUID orderId) {
        return orderMapper.toDto(getOrderEntity(orderId));
    }

    @Transactional
    public OrderDto decideOrder(UUID orderId, OrderStatusUpdateRequestDto request) {
        var decision = orderMapper.toDecision(request);
        var order = getOrderEntity(orderId);
        apply(decision, order);
        return orderMapper.toDto(order);
    }

    private PurchaseOrder getOrderEntity(UUID orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER, orderId));
    }

    private void apply(OrderDecision decision, PurchaseOrder order) {
        switch (decision.outcome()) {
            case ACCEPTED -> accept(order);
            case REJECTED -> reject(order, decision);
        }
    }

    private void accept(PurchaseOrder order) {
        order.accept();
        outboxWriter.append(OrderAcceptedPayload.EVENT_TYPE, OrderAcceptedPayload.from(order));
        logDecision(order, LogEvent.ORDER_ACCEPTED, "Order accepted");
    }

    private void reject(PurchaseOrder order, OrderDecision decision) {
        decision.rejectReason().ifPresentOrElse(order::reject, order::reject);
        outboxWriter.append(OrderRejectedPayload.EVENT_TYPE, OrderRejectedPayload.from(order));
        logDecision(order, LogEvent.ORDER_REJECTED, "Order rejected");
    }

    private void logDecision(PurchaseOrder order, LogEvent event, String message) {
        log.atInfo()
                .addKeyValue("event", event)
                .addKeyValue("orderId", order.getId())
                .addKeyValue("sourceOrderId", order.getSourceOrderId())
                .log(message);
    }
}
