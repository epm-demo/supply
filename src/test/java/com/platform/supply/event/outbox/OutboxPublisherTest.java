package com.platform.supply.event.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.supply.config.OutboxProperties;
import com.platform.supply.config.messaging.SnsTopic;
import com.platform.supply.entities.outbox.OutboxMessage;
import com.platform.supply.repositories.OutboxMessageRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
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

    private OutboxPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new OutboxPublisher(outboxRepository, snsClient, new SnsTopic(TOPIC_ARN),
                new OutboxProperties(true, Duration.ofSeconds(1), BATCH_SIZE), Clock.systemUTC());
    }

    @ParameterizedTest
    @CsvSource({"3, true", "1, false", "0, false"})
    void publishNextBatch_shouldReportMoreOnlyWhenBatchWasFull_whenMessagesPublished(int messageCount,
            boolean expectedHasMore) {
        givenBatch(IntStream.range(0, messageCount)
                .mapToObj(index -> message("ClientChanged"))
                .toArray(OutboxMessage[]::new));
        lenient().when(snsClient.publish(any(PublishRequest.class)))
                .thenReturn(PublishResponse.builder().messageId("m-1").build());

        var hasMore = publisher.publishNextBatch();

        assertThat(hasMore).isEqualTo(expectedHasMore);
    }

    @Test
    void publishNextBatch_shouldMarkMessageFailedAndSendNext_whenSnsRejectsMessagePermanently() {
        var rejected = message("ProductChanged");
        var next = message("ClientChanged");
        givenBatch(rejected, next);
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(snsRefusal(400, "InvalidParameter", "Message too long"))
                .thenReturn(PublishResponse.builder().messageId("m-2").build());

        publisher.publishNextBatch();

        assertThat(rejected)
                .extracting("failedAt")
                .isNotNull();
        assertThat(rejected)
                .extracting("sentAt")
                .isNull();
        assertThat(rejected)
                .extracting("failureReason")
                .asString()
                .contains("Message too long");
        assertSent(next);
    }

    @ParameterizedTest
    @MethodSource("transientFailures")
    void publishNextBatch_shouldStopBatchAndLeaveMessagesUnsent_whenSnsFailureIsTransient(RuntimeException failure) {
        var first = message("ClientChanged");
        var second = message("ClientChanged");
        givenBatch(first, second);
        when(snsClient.publish(any(PublishRequest.class))).thenThrow(failure);

        var hasMore = publisher.publishNextBatch();

        assertThat(hasMore).isFalse();
        verify(snsClient, times(1)).publish(any(PublishRequest.class));
        assertUntouched(first);
        assertUntouched(second);
    }

    private static Stream<Named<RuntimeException>> transientFailures() {
        return Stream.of(
                Named.of("SNS unreachable", SdkClientException.create("Unable to execute HTTP request")),
                Named.of("500 InternalError", snsRefusal(500, "InternalError", "Refused")),
                Named.of("503 ServiceUnavailable", snsRefusal(503, "ServiceUnavailable", "Refused")),
                Named.of("403 AuthorizationError", snsRefusal(403, "AuthorizationError", "Refused")),
                Named.of("429 Throttling", snsRefusal(429, "Throttling", "Refused")),
                Named.of("400 Throttling", snsRefusal(400, "Throttling", "Refused")),
                Named.of("400 ExpiredToken", snsRefusal(400, "ExpiredToken", "Refused")),
                Named.of("400 KMSDisabled", snsRefusal(400, "KMSDisabled", "Refused")));
    }

    private void givenBatch(OutboxMessage... messages) {
        when(outboxRepository.lockUnsentBatch(BATCH_SIZE)).thenReturn(List.of(messages));
    }

    private static OutboxMessage message(String eventType) {
        var payload = "{\"eventType\":\"%s\",\"version\":1}".formatted(eventType);
        return new OutboxMessage(eventType, payload);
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
