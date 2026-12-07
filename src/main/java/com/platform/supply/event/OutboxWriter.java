package com.platform.supply.event;

import java.util.UUID;

public interface OutboxWriter {

    void append(String eventType, UUID aggregateId, Object payload);
}
