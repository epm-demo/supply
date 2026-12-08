package com.platform.supply.event.outbox;

import com.platform.supply.config.OutboxProperties;
import com.platform.supply.config.messaging.SnsTopic;
import com.platform.supply.entities.outbox.OutboxMessage;
import com.platform.supply.logging.LogEvent;
import com.platform.supply.repositories.OutboxMessageRepository;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.http.HttpStatusCode;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;

@Slf4j
@Component
@ConditionalOnBooleanProperty("supply.outbox.enabled")
@RequiredArgsConstructor
public class OutboxPublisher {

    private static final String EVENT_TYPE_ATTRIBUTE = "eventType";
    private static final String STRING_DATA_TYPE = "String";
    private static final String KMS_ERROR_CODE_PREFIX = "KMS";
    private static final Set<String> TOPIC_WIDE_BAD_REQUEST_CODES =
            Set.of("ExpiredToken", "ExpiredTokenException", "RequestExpired");

    private final OutboxMessageRepository outboxRepository;
    private final SnsClient snsClient;
    private final SnsTopic topic;
    private final OutboxProperties properties;
    private final Clock clock;

    @Transactional
    public boolean publishNextBatch() {
        var batch = outboxRepository.lockUnsentBatch(properties.batchSize());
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
            return true;
        } catch (AwsServiceException e) {
            return settleRefusal(message, e);
        } catch (SdkClientException e) {
            log.atWarn()
                    .addKeyValue("event", LogEvent.OUTBOX_PUBLISH_DEFERRED)
                    .addKeyValue("outboxMessageId", message.getId())
                    .setCause(e)
                    .log("SNS unreachable, outbox message left for the next run");
            return false;
        }
    }

    private boolean settleRefusal(OutboxMessage message, AwsServiceException e) {
        if (isTopicWide(e)) {
            log.atWarn()
                    .addKeyValue("event", LogEvent.OUTBOX_PUBLISH_DEFERRED)
                    .addKeyValue("outboxMessageId", message.getId())
                    .addKeyValue("statusCode", e.statusCode())
                    .setCause(e)
                    .log("SNS unavailable, outbox message left for the next run");
            return false;
        }
        log.atError()
                .addKeyValue("event", LogEvent.OUTBOX_PUBLISH_REJECTED)
                .addKeyValue("outboxMessageId", message.getId())
                .addKeyValue("eventType", message.getEventType())
                .addKeyValue("statusCode", e.statusCode())
                .setCause(e)
                .log("SNS permanently rejected outbox message, marking it failed");
        message.markFailed(clock.instant(), e.getMessage());
        return true;
    }

    private static boolean isTopicWide(AwsServiceException e) {
        return e.statusCode() != HttpStatusCode.BAD_REQUEST
                || e.isThrottlingException()
                || e.isClockSkewException()
                || TOPIC_WIDE_BAD_REQUEST_CODES.contains(errorCode(e))
                || errorCode(e).startsWith(KMS_ERROR_CODE_PREFIX);
    }

    private static String errorCode(AwsServiceException e) {
        return Optional.ofNullable(e.awsErrorDetails())
                .map(AwsErrorDetails::errorCode)
                .orElse("");
    }

    private PublishRequest toPublishRequest(OutboxMessage message) {
        var eventTypeAttribute = MessageAttributeValue.builder()
                .dataType(STRING_DATA_TYPE)
                .stringValue(message.getEventType())
                .build();
        return PublishRequest.builder()
                .topicArn(topic.arn())
                .message(message.getPayload())
                .messageAttributes(Map.of(EVENT_TYPE_ATTRIBUTE, eventTypeAttribute))
                .build();
    }
}
