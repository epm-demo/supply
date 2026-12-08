package com.platform.supply.service;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.stream.Collectors.toCollection;
import static java.util.stream.Collectors.toSet;

import com.platform.supply.domain.ClientRepository;
import com.platform.supply.domain.Product;
import com.platform.supply.domain.ProductRepository;
import com.platform.supply.domain.PurchaseOrder;
import com.platform.supply.domain.PurchaseOrderRepository;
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
            log.info("Ignoring repeated OrderPlaced for source order {}", order.sourceOrderId());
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
        var requestedIds = order.lines().stream()
                .map(OrderPlacedPayload.Line::productId)
                .collect(toCollection(LinkedHashSet::new));
        var knownIds = productRepository.findAllById(requestedIds).stream()
                .map(Product::getId)
                .collect(toSet());
        return requestedIds.stream().filter(id -> !knownIds.contains(id)).findFirst();
    }

    private void store(OrderPlacedPayload order) {
        var purchaseOrder = new PurchaseOrder(order.sourceOrderId(), order.clientId(), order.currency());
        order.lines().forEach(line -> purchaseOrder.addLine(
                line.productId(), line.unitName(), line.coefficient(), line.quantity(), line.unitPrice()));
        orderRepository.saveAndFlush(purchaseOrder);
        log.info("Stored pending order {} for source order {}", purchaseOrder.getId(), order.sourceOrderId());
    }

    private void reject(String sourceOrderId, UUID clientId, String reason) {
        var payload = OrderRejectedPayload.forUnstoredOrder(sourceOrderId, clientId, reason);
        outboxWriter.append(OrderRejectedPayload.EVENT_TYPE, unstoredOrderAggregateId(sourceOrderId), payload);
        log.warn("Rejected source order {}: {}", sourceOrderId, reason);
    }

    private static UUID unstoredOrderAggregateId(String sourceOrderId) {
        return UUID.nameUUIDFromBytes(sourceOrderId.getBytes(UTF_8));
    }
}
