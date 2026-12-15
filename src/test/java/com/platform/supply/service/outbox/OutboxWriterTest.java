package com.platform.supply.service.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.supply.entities.outbox.OutboxMessage;
import com.platform.supply.repositories.OutboxMessageRepository;
import com.platform.supply.service.payload.ClientChangedPayload;
import com.platform.supply.service.payload.OrderRejectedPayload;
import com.platform.supply.tracing.CurrentTraceparent;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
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
class OutboxWriterTest {

    private static final UUID CLIENT_ID = UUID.fromString("5d2b7e64-0c1f-4a8e-b3f9-7a6c2e9d1b40");
    private static final UUID PRICE_TYPE_ID = UUID.fromString("9f1e3a27-4b6d-4c5e-8a10-3e7f2d6b9c88");
    private static final ClientChangedPayload CLIENT_CHANGED = new ClientChangedPayload(CLIENT_ID, "Corner store",
            "shop@example.com", PRICE_TYPE_ID);

    private static final String TRACEPARENT = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";
    private static final Instant NOW = Instant.parse("2026-12-07T09:15:30Z");

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Mock
    private OutboxMessageRepository outboxRepository;

    @Captor
    private ArgumentCaptor<OutboxMessage> messageCaptor;

    @Mock
    private CurrentTraceparent currentTraceparent;

    private OutboxWriter writer;

    @BeforeEach
    void setUp() {
        writer = new OutboxWriter(outboxRepository, jsonMapper, Clock.fixed(NOW, ZoneOffset.UTC),
                currentTraceparent);
    }

    @Test
    void append_shouldStoreUnsentMessageWithVersionOneEnvelope_whenEventAppended() {
        writer.append(ClientChangedPayload.EVENT_TYPE, CLIENT_CHANGED);

        var message = savedMessage();
        assertThat(message.getEventType()).isEqualTo(ClientChangedPayload.EVENT_TYPE);
        assertThat(message)
                .extracting("sentAt", "failedAt")
                .containsOnlyNulls();
        var envelope = jsonMapper.readTree(message.getPayload());
        assertThat(envelope.get("eventType").asString()).isEqualTo("ClientChanged");
        assertThat(envelope.get("version").asInt()).isEqualTo(1);
        assertThat(UUID.fromString(envelope.get("eventId").asString())).isNotNull();
        assertThat(envelope.get("occurredAt").asString()).isEqualTo(NOW.toString());
        assertThat(envelope.get("payload").get("clientId").asString()).isEqualTo(CLIENT_ID.toString());
    }

    @Test
    void append_shouldWriteExplicitNullOrderId_whenRejectedOrderWasNotStored() {
        var rejected = OrderRejectedPayload.forUnstoredOrder("SF-2026-000318", CLIENT_ID, "Unknown client");

        writer.append(OrderRejectedPayload.EVENT_TYPE, rejected);

        var payload = savedEnvelope().get("payload");
        assertThat(payload.has("orderId")).isTrue();
        assertThat(payload.get("orderId").isNull()).isTrue();
    }

    @Test
    void append_shouldStoreTraceparent_whenSpanActive() {
        when(currentTraceparent.value()).thenReturn(Optional.of(TRACEPARENT));

        writer.append(ClientChangedPayload.EVENT_TYPE, CLIENT_CHANGED);

        assertThat(savedMessage().getTraceparent()).isEqualTo(TRACEPARENT);
    }

    @Test
    void append_shouldLeaveTraceparentEmpty_whenNoSpan() {
        when(currentTraceparent.value()).thenReturn(Optional.empty());

        writer.append(ClientChangedPayload.EVENT_TYPE, CLIENT_CHANGED);

        assertThat(savedMessage().getTraceparent()).isNull();
    }

    private OutboxMessage savedMessage() {
        verify(outboxRepository).save(messageCaptor.capture());
        return messageCaptor.getValue();
    }

    private JsonNode savedEnvelope() {
        return jsonMapper.readTree(savedMessage().getPayload());
    }
}
