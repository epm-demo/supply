package com.platform.supply.event.outbox;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnBooleanProperty("supply.outbox.enabled")
@RequiredArgsConstructor
public class OutboxPublishScheduler {

    private final OutboxPublisher publisher;

    @Scheduled(fixedDelayString = "${supply.outbox.poll-interval}")
    public void publishPendingEvents() {
        var hasMoreToPublish = true;
        while (hasMoreToPublish) {
            hasMoreToPublish = publisher.publishNextBatch();
        }
    }
}
