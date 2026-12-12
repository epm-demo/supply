package com.platform.supply.event.outbox;

import com.platform.supply.logging.LogEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

@Slf4j
@Component
@ConditionalOnBooleanProperty("supply.outbox.enabled")
@RequiredArgsConstructor
public class OutboxPublishScheduler {

    private final OutboxPublisher publisher;

    @Scheduled(fixedDelayString = "${supply.outbox.poll-interval}")
    public void publishPendingEvents() {
        try {
            publishUntilDrained();
        } catch (DataAccessException | TransactionException e) {
            log.atError()
                    .addKeyValue("event", LogEvent.OUTBOX_RUN_FAILED)
                    .setCause(e)
                    .log("Outbox run failed on the database and is retried on the next poll");
        }
    }

    private void publishUntilDrained() {
        var hasMoreToPublish = true;
        while (hasMoreToPublish) {
            hasMoreToPublish = publisher.publishNextBatch();
        }
    }
}
