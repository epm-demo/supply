package com.platform.supply.event.outbox;

import com.platform.supply.config.OutboxProperties;
import com.platform.supply.config.messaging.SnsTopic;
import com.platform.supply.entities.outbox.OutboxMessage;
import com.platform.supply.logging.LogEvent;
import com.platform.supply.repositories.OutboxMessageRepository;
import java.time.Clock;
import java.util.HashMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;

@Slf4j
@Component
@ConditionalOnBooleanProperty("supply.outbox.enabled")
@RequiredArgsConstructor
public class OutboxPublisher {

    private static final String EVENT_TYPE_ATTRIBUTE = "eventType";
    private static final String TRACEPARENT_ATTRIBUTE = "traceparent";
    private static final String STRING_DATA_TYPE = "String";

    private final OutboxMessageRepository outboxRepository;
    private final SnsClient snsClient;
    private final EventIdReader eventIdReader;
    private final SnsTopic topic;
    private final OutboxProperties properties;
    private final Clock clock;

    @Transactional
    public boolean publishNextBatch() {
        var batch = outboxRepository.lockDueBatch(clock.instant(), properties.batchSize());
        var published = 0;
        for (var message : batch) {
            if (!tryPublish(message)) {
                logBatchPublished(published);
                return false;
            }
            published++;
        }
        logBatchPublished(published);
        return batch.size() == properties.batchSize();
    }

    private void logBatchPublished(int published) {
        if (published > 0) {
            log.atInfo()
                    .addKeyValue("event", LogEvent.OUTBOX_BATCH_PUBLISHED)
                    .addKeyValue("published", published)
                    .log("Outbox batch published");
        }
    }

    private boolean tryPublish(OutboxMessage message) {
        try {
            snsClient.publish(toPublishRequest(message));
            message.markSent(clock.instant());
            logPublished(message);
            return true;
        } catch (SdkException e) {
            return settleFailure(message, e);
        }
    }

    private void logPublished(OutboxMessage message) {
        withEventId(log.atInfo(), message)
                .addKeyValue("event", LogEvent.OUTBOX_MESSAGE_PUBLISHED)
                .addKeyValue("outboxMessageId", message.getId())
                .addKeyValue("eventType", message.getEventType())
                .addKeyValue("attempt", message.getAttempts() + 1)
                .log("Outbox message published");
    }

    private LoggingEventBuilder withEventId(LoggingEventBuilder logEvent, OutboxMessage message) {
        eventIdReader.read(message.getPayload()).ifPresent(eventId -> logEvent.addKeyValue("eventId", eventId));
        return logEvent;
    }

    private boolean settleFailure(OutboxMessage message, SdkException e) {
        if (SnsMessageFaults.isCausedByMessage(e)) {
            markFailed(message, e);
            return true;
        }
        deferRetry(message, e);
        return false;
    }

    private void deferRetry(OutboxMessage message, SdkException e) {
        var delay = properties.retry().delayAfter(message.getAttempts() + 1);
        var nextAttemptAt = clock.instant().plus(delay);
        message.deferRetry(nextAttemptAt);
        failedAttemptLog(message, e)
                .addKeyValue("nextAttemptAt", nextAttemptAt)
                .log("Outbox message could not be published and will be retried");
    }

    private void markFailed(OutboxMessage message, SdkException e) {
        message.markFailed(clock.instant(), e.getMessage());
        failedAttemptLog(message, e).log("SNS refused the outbox message itself");
        withEventId(log.atError(), message)
                .addKeyValue("event", LogEvent.OUTBOX_MESSAGE_FAILED)
                .addKeyValue("outboxMessageId", message.getId())
                .addKeyValue("eventType", message.getEventType())
                .addKeyValue("attempts", message.getAttempts())
                .log("Outbox message marked failed and will not be retried");
    }

    private LoggingEventBuilder failedAttemptLog(OutboxMessage message, SdkException e) {
        return withEventId(log.atError(), message)
                .addKeyValue("event", LogEvent.OUTBOX_PUBLISH_FAILED)
                .addKeyValue("outboxMessageId", message.getId())
                .addKeyValue("eventType", message.getEventType())
                .addKeyValue("attempt", message.getAttempts())
                .addKeyValue("errorCode", SnsMessageFaults.errorCode(e))
                .setCause(e);
    }

    private PublishRequest toPublishRequest(OutboxMessage message) {
        var attributes = new HashMap<String, MessageAttributeValue>();
        attributes.put(EVENT_TYPE_ATTRIBUTE, stringAttribute(message.getEventType()));
        if (message.getTraceparent() != null) {
            attributes.put(TRACEPARENT_ATTRIBUTE, stringAttribute(message.getTraceparent()));
        }
        return PublishRequest.builder()
                .topicArn(topic.arn())
                .message(message.getPayload())
                .messageAttributes(attributes)
                .build();
    }

    private MessageAttributeValue stringAttribute(String value) {
        return MessageAttributeValue.builder().dataType(STRING_DATA_TYPE).stringValue(value).build();
    }
}
