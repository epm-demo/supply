package com.platform.supply.service.outbox;

import com.platform.supply.entities.outbox.OutboxMessage;
import com.platform.supply.repositories.OutboxMessageRepository;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class OutboxEventWriter implements OutboxWriter {

    private static final int PAYLOAD_VERSION = 1;

    private final OutboxMessageRepository outboxRepository;
    private final JsonMapper jsonMapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(String eventType, UUID aggregateId, Object payload) {
        var envelope = new EventEnvelope<>(UUID.randomUUID(), eventType, PAYLOAD_VERSION, Instant.now(), payload);
        var serializedEnvelope = jsonMapper.writeValueAsString(envelope);
        outboxRepository.save(new OutboxMessage(eventType, aggregateId, serializedEnvelope));
    }
}
