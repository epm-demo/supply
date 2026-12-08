package com.platform.supply.service.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.platform.supply.entities.outbox.OutboxMessage;
import com.platform.supply.repositories.OutboxMessageRepository;
import com.platform.supply.service.payload.ClientChangedPayload;
import com.platform.supply.service.payload.OrderRejectedPayload;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class OutboxEventWriterTest {

    private static final UUID CLIENT_ID = UUID.fromString("5d2b7e64-0c1f-4a8e-b3f9-7a6c2e9d1b40");
    private static final UUID PRICE_TYPE_ID = UUID.fromString("9f1e3a27-4b6d-4c5e-8a10-3e7f2d6b9c88");
    private static final ClientChangedPayload CLIENT_CHANGED =
            new ClientChangedPayload(CLIENT_ID, "Corner store", "shop@example.com", PRICE_TYPE_ID);

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Mock
    private OutboxMessageRepository outboxRepository;

    @Captor
    private ArgumentCaptor<OutboxMessage> messageCaptor;

    private OutboxEventWriter writer;

    @BeforeEach
    void setUp() {
        writer = new OutboxEventWriter(outboxRepository, jsonMapper);
    }

    @Test
    void append_shouldStoreEventTypeAndAggregateId_whenEventAppended() {
        writer.append(ClientChangedPayload.EVENT_TYPE, CLIENT_ID, CLIENT_CHANGED);

        var message = savedMessage();
        assertThat(message.getEventType()).isEqualTo(ClientChangedPayload.EVENT_TYPE);
        assertThat(message)
                .extracting("aggregateId")
                .isEqualTo(CLIENT_ID);
    }

    @Test
    void append_shouldLeaveMessageUnsent_whenEventAppended() {
        writer.append(ClientChangedPayload.EVENT_TYPE, CLIENT_ID, CLIENT_CHANGED);

        assertThat(savedMessage())
                .extracting("sentAt", "failedAt")
                .containsOnlyNulls();
    }

    @Test
    void append_shouldWrapPayloadInVersionOneEnvelope_whenEventAppended() {
        writer.append(ClientChangedPayload.EVENT_TYPE, CLIENT_ID, CLIENT_CHANGED);

        var envelope = savedEnvelope();
        assertThat(envelope.get("eventType").asString()).isEqualTo("ClientChanged");
        assertThat(envelope.get("version").asInt()).isEqualTo(1);
        assertThat(UUID.fromString(envelope.get("eventId").asString())).isNotNull();
    }

    @Test
    void append_shouldWriteOccurredAtAsIsoUtcTimestamp_whenEventAppended() {
        var before = Instant.now();

        writer.append(ClientChangedPayload.EVENT_TYPE, CLIENT_ID, CLIENT_CHANGED);

        var occurredAt = savedEnvelope().get("occurredAt");
        assertThat(occurredAt.isString()).isTrue();
        assertThat(occurredAt.asString()).endsWith("Z");
        assertThat(Instant.parse(occurredAt.asString())).isBetween(before, Instant.now());
    }

    @Test
    void append_shouldSerializePayloadFieldsPerContract_whenEventAppended() {
        writer.append(ClientChangedPayload.EVENT_TYPE, CLIENT_ID, CLIENT_CHANGED);

        var payload = savedEnvelope().get("payload");
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("clientId", "name", "email", "priceTypeId");
        assertThat(payload.get("clientId").asString()).isEqualTo(CLIENT_ID.toString());
        assertThat(payload.get("email").asString()).isEqualTo("shop@example.com");
        assertThat(payload.get("priceTypeId").asString()).isEqualTo(PRICE_TYPE_ID.toString());
    }

    @Test
    void append_shouldWriteExplicitNullOrderId_whenRejectedOrderWasNotStored() {
        var rejected = OrderRejectedPayload.forUnstoredOrder("SF-2026-000318", CLIENT_ID, "Unknown client");

        writer.append(OrderRejectedPayload.EVENT_TYPE, UUID.randomUUID(), rejected);

        var payload = savedEnvelope().get("payload");
        assertThat(payload.has("orderId")).isTrue();
        assertThat(payload.get("orderId").isNull()).isTrue();
    }

    @Test
    void append_shouldGenerateDistinctEventIds_whenSameEventAppendedTwice() {
        writer.append(ClientChangedPayload.EVENT_TYPE, CLIENT_ID, CLIENT_CHANGED);
        writer.append(ClientChangedPayload.EVENT_TYPE, CLIENT_ID, CLIENT_CHANGED);

        verify(outboxRepository, times(2)).save(messageCaptor.capture());
        assertThat(messageCaptor.getAllValues())
                .extracting(message -> jsonMapper.readTree(message.getPayload()).get("eventId").asString())
                .doesNotHaveDuplicates();
    }

    private OutboxMessage savedMessage() {
        verify(outboxRepository).save(messageCaptor.capture());
        return messageCaptor.getValue();
    }

    private JsonNode savedEnvelope() {
        return jsonMapper.readTree(savedMessage().getPayload());
    }
}
