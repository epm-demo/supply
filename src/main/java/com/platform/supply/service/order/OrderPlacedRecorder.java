package com.platform.supply.service.order;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.stream.Collectors.toCollection;
import static java.util.stream.Collectors.toSet;

import com.platform.supply.entities.order.PurchaseOrder;
import com.platform.supply.entities.product.Product;
import com.platform.supply.logging.LogEvent;
import com.platform.supply.repositories.ClientRepository;
import com.platform.supply.repositories.ProductRepository;
import com.platform.supply.repositories.PurchaseOrderRepository;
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
    private final ClientRepository clientRepository;
    private final ProductRepository productRepository;
    private final OutboxWriter outboxWriter;

    @Transactional
    public void record(OrderPlacedPayload order) {
        if (orderRepository.existsBySourceOrderId(order.sourceOrderId())) {
            log.atInfo()
                    .addKeyValue("event", LogEvent.ORDER_PLACED_DUPLICATE_IGNORED)
                    .addKeyValue("sourceOrderId", order.sourceOrderId())
                    .log("Repeated OrderPlaced ignored");
            return;
        }
        findUnknownReference(order).ifPresentOrElse(
                reason -> reject(order.sourceOrderId(), order.clientId(), reason),
                () -> store(order));
    }

    @Transactional(readOnly = true)
    public boolean isRecorded(String sourceOrderId) {
        return orderRepository.existsBySourceOrderId(sourceOrderId);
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
        var purchaseOrder = new PurchaseOrder(order.sourceOrderId(), order.clientId(), order.currency());
        order.lines().forEach(line -> purchaseOrder.addLine(
                line.productId(), line.unitName(), line.coefficient(), line.quantity(), line.unitPrice()));
        orderRepository.saveAndFlush(purchaseOrder);
        log.atInfo()
                .addKeyValue("event", LogEvent.ORDER_PLACED_STORED)
                .addKeyValue("orderId", purchaseOrder.getId())
                .addKeyValue("sourceOrderId", order.sourceOrderId())
                .addKeyValue("clientId", order.clientId())
                .log("Order placed and stored as pending");
    }

    private void reject(String sourceOrderId, UUID clientId, String reason) {
        var payload = OrderRejectedPayload.forUnstoredOrder(sourceOrderId, clientId, reason);
        outboxWriter.append(OrderRejectedPayload.EVENT_TYPE, unstoredOrderAggregateId(sourceOrderId), payload);
        log.atWarn()
                .addKeyValue("event", LogEvent.ORDER_AUTO_REJECTED)
                .addKeyValue("sourceOrderId", sourceOrderId)
                .addKeyValue("clientId", clientId)
                .addKeyValue("reason", reason)
                .log("Order rejected automatically");
    }

    private static UUID unstoredOrderAggregateId(String sourceOrderId) {
        return UUID.nameUUIDFromBytes(sourceOrderId.getBytes(UTF_8));
    }
}
