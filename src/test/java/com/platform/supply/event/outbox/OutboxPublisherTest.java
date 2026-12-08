package com.platform.supply.event.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.supply.config.OutboxProperties;
import com.platform.supply.config.messaging.SnsTopic;
import com.platform.supply.entities.outbox.OutboxMessage;
import com.platform.supply.repositories.OutboxMessageRepository;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sns.model.PublishResponse;
import software.amazon.awssdk.services.sns.model.SnsException;

@ExtendWith(MockitoExtension.class)
class OutboxPublisherTest {

    private static final String TOPIC_ARN = "arn:aws:sns:us-east-1:000000000000:events";
    private static final int BATCH_SIZE = 3;

    @Mock
    private OutboxMessageRepository outboxRepository;

    @Mock
    private SnsClient snsClient;

    @Captor
    private ArgumentCaptor<PublishRequest> requestCaptor;

    private OutboxPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new OutboxPublisher(outboxRepository, snsClient, new SnsTopic(TOPIC_ARN),
                new OutboxProperties(true, Duration.ofSeconds(1), BATCH_SIZE));
    }

    @Test
    void publishNextBatch_shouldPublishEnvelopeWithEventTypeAttribute_whenMessageUnsent() {
        var message = message("ClientChanged");
        givenBatch(message);
        givenPublishSucceeds();

        publisher.publishNextBatch();

        verify(snsClient).publish(requestCaptor.capture());
        var request = requestCaptor.getValue();
        assertThat(request.topicArn()).isEqualTo(TOPIC_ARN);
        assertThat(request.message()).isEqualTo(message.getPayload());
        assertThat(request.messageAttributes().get("eventType").dataType()).isEqualTo("String");
        assertThat(request.messageAttributes().get("eventType").stringValue()).isEqualTo("ClientChanged");
    }

    @Test
    void publishNextBatch_shouldMarkEveryMessageSent_whenSnsAcceptsAll() {
        var first = message("ClientChanged");
        var second = message("ProductChanged");
        givenBatch(first, second);
        givenPublishSucceeds();

        publisher.publishNextBatch();

        assertSent(first);
        assertSent(second);
    }

    @Test
    void publishNextBatch_shouldReportMoreToPublish_whenBatchWasFull() {
        givenBatch(message("ClientChanged"), message("ClientChanged"), message("ClientChanged"));
        givenPublishSucceeds();

        var hasMore = publisher.publishNextBatch();

        assertThat(hasMore).isTrue();
    }

    @Test
    void publishNextBatch_shouldReportNothingMore_whenBatchWasNotFull() {
        givenBatch(message("ClientChanged"));
        givenPublishSucceeds();

        var hasMore = publisher.publishNextBatch();

        assertThat(hasMore).isFalse();
    }

    @Test
    void publishNextBatch_shouldReportNothingMore_whenNoUnsentMessages() {
        givenBatch();

        var hasMore = publisher.publishNextBatch();

        assertThat(hasMore).isFalse();
    }

    @Test
    void publishNextBatch_shouldMarkMessageFailedWithReason_whenSnsRejectsItPermanently() {
        var rejected = message("ProductChanged");
        givenBatch(rejected);
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(snsRefusal(400, "InvalidParameter", "Message too long"));

        publisher.publishNextBatch();

        assertThat(rejected)
                .extracting("failedAt")
                .isNotNull();
        assertThat(rejected)
                .extracting("failureReason")
                .asString()
                .contains("Message too long");
        assertThat(rejected)
                .extracting("sentAt")
                .isNull();
    }

    @Test
    void publishNextBatch_shouldContinueWithNextMessage_whenEarlierMessageRejectedPermanently() {
        var rejected = message("ProductChanged");
        var next = message("ClientChanged");
        givenBatch(rejected, next);
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(snsRefusal(400, "InvalidParameter", "Message too long"))
                .thenReturn(PublishResponse.builder().messageId("m-2").build());

        publisher.publishNextBatch();

        assertSent(next);
    }

    @Test
    void publishNextBatch_shouldStopBatchAndLeaveMessagesUnsent_whenSnsUnreachable() {
        var first = message("ClientChanged");
        var second = message("ClientChanged");
        givenBatch(first, second);
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(SdkClientException.create("Unable to execute HTTP request"));

        var hasMore = publisher.publishNextBatch();

        assertThat(hasMore).isFalse();
        verify(snsClient, times(1)).publish(any(PublishRequest.class));
        assertUntouched(first);
        assertUntouched(second);
    }

    @ParameterizedTest
    @CsvSource({
            "500, InternalError",
            "503, ServiceUnavailable",
            "403, AuthorizationError",
            "429, Throttling",
            "400, Throttling",
            "400, ExpiredToken",
            "400, KMSDisabled"
    })
    void publishNextBatch_shouldStopBatchAndLeaveMessagesUnsent_whenSnsRefusalIsTransient(int status, String code) {
        var first = message("ClientChanged");
        var second = message("ClientChanged");
        givenBatch(first, second);
        when(snsClient.publish(any(PublishRequest.class))).thenThrow(snsRefusal(status, code, "Refused"));

        var hasMore = publisher.publishNextBatch();

        assertThat(hasMore).isFalse();
        verify(snsClient, times(1)).publish(any(PublishRequest.class));
        assertUntouched(first);
        assertUntouched(second);
    }

    private void givenBatch(OutboxMessage... messages) {
        when(outboxRepository.lockUnsentBatch(BATCH_SIZE)).thenReturn(List.of(messages));
    }

    private void givenPublishSucceeds() {
        when(snsClient.publish(any(PublishRequest.class)))
                .thenReturn(PublishResponse.builder().messageId("m-1").build());
    }

    private static OutboxMessage message(String eventType) {
        var payload = "{\"eventType\":\"%s\",\"version\":1}".formatted(eventType);
        return new OutboxMessage(eventType, UUID.randomUUID(), payload);
    }

    private static AwsServiceException snsRefusal(int status, String errorCode, String errorMessage) {
        return SnsException.builder()
                .statusCode(status)
                .message(errorMessage)
                .awsErrorDetails(AwsErrorDetails.builder()
                        .errorCode(errorCode)
                        .errorMessage(errorMessage)
                        .serviceName("Sns")
                        .build())
                .build();
    }

    private static void assertSent(OutboxMessage message) {
        assertThat(message)
                .extracting("sentAt")
                .isNotNull();
        assertThat(message)
                .extracting("failedAt")
                .isNull();
    }

    private static void assertUntouched(OutboxMessage message) {
        assertThat(message)
                .extracting("sentAt", "failedAt")
                .containsOnlyNulls();
    }
}
