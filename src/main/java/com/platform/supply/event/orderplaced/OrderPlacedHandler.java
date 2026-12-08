package com.platform.supply.event.orderplaced;

import static java.util.stream.Collectors.joining;

import com.platform.supply.logging.LogEvent;
import com.platform.supply.service.order.OrderPlacedRecorder;
import com.platform.supply.service.outbox.EventEnvelope;
import com.platform.supply.service.payload.OrderPlacedPayload;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderPlacedHandler {

    private static final String ORDER_PLACED = "OrderPlaced";
    private static final int SUPPORTED_VERSION = 1;
    private static final TypeReference<EventEnvelope<JsonNode>> ENVELOPE_TYPE = new TypeReference<>() {
    };

    private final JsonMapper jsonMapper;
    private final Validator validator;
    private final OrderPlacedRecorder recorder;

    public void handle(String messageBody) {
        record(validated(toOrder(readPayload(messageBody))));
    }

    private void record(OrderPlacedPayload order) {
        try {
            recorder.record(order);
        } catch (DataIntegrityViolationException e) {
            if (!recorder.isRecorded(order.sourceOrderId())) {
                throw e;
            }
            log.atInfo()
                    .addKeyValue("event", LogEvent.ORDER_PLACED_STORED_CONCURRENTLY)
                    .addKeyValue("sourceOrderId", order.sourceOrderId())
                    .log("Order was stored concurrently by another consumer");
        }
    }

    private JsonNode readPayload(String messageBody) {
        var envelope = readEnvelope(messageBody);
        requireSupported(envelope);
        var payload = envelope.payload();
        if (payload == null || payload.isNull() || payload.isMissingNode()) {
            throw new UnprocessableEventException("OrderPlaced event has no payload");
        }
        return payload;
    }

    private EventEnvelope<JsonNode> readEnvelope(String messageBody) {
        try {
            return jsonMapper.readValue(messageBody, ENVELOPE_TYPE);
        } catch (JacksonException e) {
            throw new UnprocessableEventException("Message body is not a valid event envelope", e);
        }
    }

    private static void requireSupported(EventEnvelope<JsonNode> envelope) {
        if (!ORDER_PLACED.equals(envelope.eventType()) || envelope.version() != SUPPORTED_VERSION) {
            throw new UnprocessableEventException(
                    "Unsupported event %s version %d".formatted(envelope.eventType(), envelope.version()));
        }
    }

    private OrderPlacedPayload toOrder(JsonNode payload) {
        try {
            return jsonMapper.treeToValue(payload, OrderPlacedPayload.class);
        } catch (JacksonException e) {
            throw new UnprocessableEventException("OrderPlaced payload does not match the contract", e);
        }
    }

    private OrderPlacedPayload validated(OrderPlacedPayload order) {
        var violations = validator.validate(order);
        if (!violations.isEmpty()) {
            throw new UnprocessableEventException("Invalid OrderPlaced payload: " + describe(violations));
        }
        return order;
    }

    private static String describe(Set<ConstraintViolation<OrderPlacedPayload>> violations) {
        return violations.stream()
                .map(violation -> violation.getPropertyPath() + " " + violation.getMessage())
                .sorted()
                .collect(joining(", "));
    }
}
