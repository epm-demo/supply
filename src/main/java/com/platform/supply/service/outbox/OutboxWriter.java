package com.platform.supply.service.outbox;

import java.util.UUID;

public interface OutboxWriter {

    void append(String eventType, UUID aggregateId, Object payload);
}
