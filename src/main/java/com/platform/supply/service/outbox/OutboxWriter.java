package com.platform.supply.service.outbox;

import com.platform.supply.entities.outbox.OutboxMessage;
import com.platform.supply.repositories.OutboxMessageRepository;
import com.platform.supply.tracing.CurrentTraceparent;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class OutboxWriter {

    private static final int PAYLOAD_VERSION = 1;

    private final OutboxMessageRepository outboxRepository;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final CurrentTraceparent currentTraceparent;

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(String eventType, Object payload) {
        var envelope = new EventEnvelope<>(UUID.randomUUID(), eventType, PAYLOAD_VERSION, clock.instant(), payload);
        var serializedEnvelope = jsonMapper.writeValueAsString(envelope);
        outboxRepository
                .save(new OutboxMessage(eventType, serializedEnvelope, currentTraceparent.value().orElse(null)));
    }
}
