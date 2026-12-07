package com.platform.supply.service;

import com.platform.supply.domain.PurchaseOrder;
import com.platform.supply.domain.PurchaseOrderRepository;
import com.platform.supply.service.outbox.OutboxWriter;
import com.platform.supply.service.payload.OrderAcceptedPayload;
import com.platform.supply.service.payload.OrderRejectedPayload;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderService {

    private static final String ORDER = "Order";

    private final PurchaseOrderRepository orderRepository;
    private final OutboxWriter outboxWriter;

    @Transactional(readOnly = true)
    public <T> List<T> listOrders(OrderFilter filter, Function<? super PurchaseOrder, T> view) {
        return orderRepository.findAll(filter.toSpecification(), Sort.by("createdAt")).stream()
                .<T>map(view)
                .toList();
    }

    @Transactional(readOnly = true)
    public <T> T getOrder(UUID orderId, Function<? super PurchaseOrder, T> view) {
        return orderRepository.findById(orderId)
                .map(view)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER, orderId));
    }

    @Transactional
    public <T> T decideOrder(UUID orderId, OrderDecision decision, Function<? super PurchaseOrder, T> view) {
        var order = orderRepository.findForUpdateById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER, orderId));
        if (!order.isPending()) {
            throw new ResourceConflictException(
                    "Order %s is already %s and cannot be decided again".formatted(orderId, order.getStatus()));
        }
        switch (decision.outcome()) {
            case ACCEPTED -> accept(order);
            case REJECTED -> reject(order, decision);
        }
        return view.apply(order);
    }

    private void accept(PurchaseOrder order) {
        order.accept();
        outboxWriter.append(OrderAcceptedPayload.EVENT_TYPE, order.getId(), OrderAcceptedPayload.from(order));
    }

    private void reject(PurchaseOrder order, OrderDecision decision) {
        decision.rejectReason().ifPresentOrElse(order::reject, order::reject);
        outboxWriter.append(OrderRejectedPayload.EVENT_TYPE, order.getId(), OrderRejectedPayload.from(order));
    }
}
