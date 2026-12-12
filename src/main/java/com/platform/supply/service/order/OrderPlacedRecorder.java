package com.platform.supply.service.order;

import static java.util.stream.Collectors.toCollection;
import static java.util.stream.Collectors.toSet;

import com.platform.supply.entities.order.PurchaseOrder;
import com.platform.supply.entities.order.RejectedOrderPlacement;
import com.platform.supply.entities.product.Product;
import com.platform.supply.logging.LogEvent;
import com.platform.supply.repositories.ClientRepository;
import com.platform.supply.repositories.ProductRepository;
import com.platform.supply.repositories.PurchaseOrderRepository;
import com.platform.supply.repositories.RejectedOrderPlacementRepository;
import com.platform.supply.service.outbox.OutboxWriter;
import com.platform.supply.service.payload.OrderPlacedPayload;
import com.platform.supply.service.payload.OrderRejectedPayload;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderPlacedRecorder {

    private final PurchaseOrderRepository orderRepository;
    private final RejectedOrderPlacementRepository rejectionRepository;
    private final ClientRepository clientRepository;
    private final ProductRepository productRepository;
    private final OutboxWriter outboxWriter;

    @Transactional
    public void record(OrderPlacedPayload order) {
        if (isRecorded(order.sourceOrderId())) {
            logDuplicateIgnored(order);
            return;
        }
        findUnknownReference(order).ifPresentOrElse(
                reason -> reject(order, reason),
                () -> store(order));
    }

    public boolean isRecorded(String sourceOrderId) {
        return orderRepository.existsBySourceOrderId(sourceOrderId)
                || rejectionRepository.existsBySourceOrderId(sourceOrderId);
    }

    private Optional<String> findUnknownReference(OrderPlacedPayload order) {
        if (!clientRepository.existsById(order.clientId())) {
            return Optional.of("Unknown client " + order.clientId());
        }
        return findUnknownProduct(order).map(productId -> "Unknown product " + productId);
    }

    private Optional<UUID> findUnknownProduct(OrderPlacedPayload order) {
        var requestedIds = order.lines()
                .stream()
                .map(OrderPlacedPayload.Line::productId)
                .collect(toCollection(LinkedHashSet::new));
        var knownIds = productRepository.findAllById(requestedIds)
                .stream()
                .map(Product::getId)
                .collect(toSet());
        return requestedIds.stream()
                .filter(id -> !knownIds.contains(id))
                .findFirst();
    }

    private void store(OrderPlacedPayload order) {
        var purchaseOrder = new PurchaseOrder(order.sourceOrderId(), order.clientId());
        order.lines()
                .forEach(line -> purchaseOrder.addLine(
                        line.productId(), line.unitName(), line.coefficient(), line.quantity(), line.unitPrice()));
        orderRepository.saveAndFlush(purchaseOrder);
        log.atInfo()
                .addKeyValue("event", LogEvent.ORDER_PLACED_STORED)
                .addKeyValue("orderId", purchaseOrder.getId())
                .addKeyValue("sourceOrderId", order.sourceOrderId())
                .addKeyValue("clientId", order.clientId())
                .log("Order placed and stored as pending");
    }

    private void reject(OrderPlacedPayload order, String reason) {
        rejectionRepository.saveAndFlush(new RejectedOrderPlacement(order.sourceOrderId(), order.clientId(), reason));
        var payload = OrderRejectedPayload.forUnstoredOrder(order.sourceOrderId(), order.clientId(), reason);
        outboxWriter.append(OrderRejectedPayload.EVENT_TYPE, payload);
        log.atWarn()
                .addKeyValue("event", LogEvent.ORDER_AUTO_REJECTED)
                .addKeyValue("sourceOrderId", order.sourceOrderId())
                .addKeyValue("clientId", order.clientId())
                .addKeyValue("reason", reason)
                .log("Order rejected automatically");
    }

    private void logDuplicateIgnored(OrderPlacedPayload order) {
        log.atInfo()
                .addKeyValue("event", LogEvent.ORDER_PLACED_DUPLICATE_IGNORED)
                .addKeyValue("sourceOrderId", order.sourceOrderId())
                .log("Repeated OrderPlaced ignored");
    }
}
