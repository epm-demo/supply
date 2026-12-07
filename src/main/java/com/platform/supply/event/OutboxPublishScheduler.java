package com.platform.supply.event;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnBooleanProperty("supply.outbox.enabled")
@RequiredArgsConstructor
class OutboxPublishScheduler {

    private final OutboxPublisher publisher;

    @Scheduled(fixedDelayString = "${supply.outbox.poll-interval}")
    void publishPendingEvents() {
        var hasMoreToPublish = true;
        while (hasMoreToPublish) {
            hasMoreToPublish = publisher.publishNextBatch();
        }
    }
}
