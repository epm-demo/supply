package com.platform.supply.event;

import java.time.Instant;
import java.util.UUID;

record EventEnvelope<T>(UUID eventId, String eventType, int version, Instant occurredAt, T payload) {
}
