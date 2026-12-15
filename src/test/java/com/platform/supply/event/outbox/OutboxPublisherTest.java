package com.platform.supply.event.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import com.platform.supply.config.OutboxProperties;
import com.platform.supply.config.messaging.SnsTopic;
import com.platform.supply.entities.outbox.OutboxMessage;
import com.platform.supply.fixture.LogCapture;
import com.platform.supply.logging.LogEvent;
import com.platform.supply.repositories.OutboxMessageRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.exception.ApiCallAttemptTimeoutException;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sns.model.PublishResponse;
import software.amazon.awssdk.services.sns.model.SnsException;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class OutboxPublisherTest {

    private static final String TOPIC_ARN = "arn:aws:sns:us-east-1:000000000000:events";
    private static final int BATCH_SIZE = 3;
    private static final String EVENT_ID = "5b1f0c2e-0000-4000-8000-000000000001";
    private static final String TRACEPARENT = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";
    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");
    private static final Duration INITIAL_RETRY_DELAY = Duration.ofSeconds(5);
    private static final Duration MAX_RETRY_DELAY = Duration.ofMinutes(5);

    @Mock
    private OutboxMessageRepository outboxRepository;

    @Mock
    private SnsClient snsClient;

    private OutboxPublisher publisher;

    private LogCapture logs;

    @BeforeEach
    void setUp() {
        logs = LogCapture.of(OutboxPublisher.class);
        publisher = new OutboxPublisher(outboxRepository, snsClient,
                new EventIdReader(JsonMapper.builder().build()), new SnsTopic(TOPIC_ARN),
                new OutboxProperties(true, Duration.ofSeconds(1), BATCH_SIZE,
                        new OutboxProperties.Retry(INITIAL_RETRY_DELAY, MAX_RETRY_DELAY)),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @AfterEach
    void releaseLogs() {
        logs.close();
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

    @ParameterizedTest
    @MethodSource("transientFailures")
    void publishNextBatch_shouldCountAttemptAndScheduleRetry_whenSnsFailureIsNotAboutMessage(
            RuntimeException failure) {
        var message = message("ClientChanged");
        givenBatch(message);
        when(snsClient.publish(any(PublishRequest.class))).thenThrow(failure);

        publisher.publishNextBatch();

        assertThat(message.getAttempts()).isEqualTo(1);
        assertThat(message)
                .extracting("nextAttemptAt")
                .isEqualTo(NOW.plus(INITIAL_RETRY_DELAY));
        assertUntouched(message);
    }

    @ParameterizedTest
    @CsvSource({"1, PT10S", "2, PT20S", "5, PT2M40S", "6, PT5M", "40, PT5M"})
    void publishNextBatch_shouldDoubleRetryDelayUpToMax_whenMessageFailedBefore(int previousAttempts,
            Duration expectedDelay) {
        var message = messageWithAttempts(previousAttempts);
        givenBatch(message);
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(snsRefusal(404, "NotFound", "Topic does not exist"));

        publisher.publishNextBatch();

        assertThat(message.getAttempts()).isEqualTo(previousAttempts + 1);
        assertThat(message)
                .extracting("nextAttemptAt")
                .isEqualTo(NOW.plus(expectedDelay));
    }

    @Test
    void publishNextBatch_shouldMarkMessageFailedWithoutRetry_whenSnsRejectsInvalidParameterValue() {
        var message = message("ProductChanged");
        givenBatch(message);
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(snsRefusal(400, "InvalidParameterValue", "Invalid parameter: Message too long"));

        publisher.publishNextBatch();

        assertThat(message)
                .extracting("failedAt", "nextAttemptAt")
                .containsExactly(NOW, null);
    }

    private static Stream<Named<RuntimeException>> transientFailures() {
        return Stream.of(
                Named.of("SNS unreachable", SdkClientException.create("Unable to execute HTTP request")),
                Named.of("API call timeout", ApiCallTimeoutException.builder()
                        .message("Client execution timed out")
                        .build()),
                Named.of("API call attempt timeout", ApiCallAttemptTimeoutException.builder()
                        .message("HTTP request execution did not complete")
                        .build()),
                Named.of("500 InternalError", snsRefusal(500, "InternalError", "Refused")),
                Named.of("503 ServiceUnavailable", snsRefusal(503, "ServiceUnavailable", "Refused")),
                Named.of("403 AuthorizationError", snsRefusal(403, "AuthorizationError", "Refused")),
                Named.of("429 Throttling", snsRefusal(429, "Throttling", "Refused")),
                Named.of("400 Throttling", snsRefusal(400, "Throttling", "Refused")),
                Named.of("400 ExpiredToken", snsRefusal(400, "ExpiredToken", "Refused")),
                Named.of("400 KMSDisabled", snsRefusal(400, "KMSDisabled", "Refused")),
                Named.of("404 NotFound topic", snsRefusal(404, "NotFound", "Topic does not exist")),
                Named.of("400 InvalidParameter TopicArn", snsRefusal(400, "InvalidParameter",
                        "Invalid parameter: TopicArn")));
    }

    @Test
    void publishNextBatch_shouldSendTraceparentAttribute_whenStored() {
        givenBatch(messageWithTraceparent(TRACEPARENT));
        givenPublishSucceeds();

        publisher.publishNextBatch();

        assertThat(publishedRequests())
                .singleElement()
                .extracting(request -> request.messageAttributes().get("traceparent"))
                .isEqualTo(MessageAttributeValue.builder().dataType("String").stringValue(TRACEPARENT).build());
    }

    @Test
    void publishNextBatch_shouldOmitTraceparentAttribute_whenNotStored() {
        givenBatch(messageWithTraceparent(null));
        givenPublishSucceeds();

        publisher.publishNextBatch();

        assertThat(publishedRequests())
                .singleElement()
                .satisfies(request -> assertThat(request.messageAttributes())
                        .containsOnlyKeys("eventType"));
    }

    @Test
    void publishNextBatch_shouldKeepTraceparent_whenRetryDeferred() {
        var message = messageWithTraceparent(TRACEPARENT);
        givenBatch(message);
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(SdkClientException.create("Unable to execute HTTP request"))
                .thenReturn(PublishResponse.builder().messageId("m-1").build());

        publisher.publishNextBatch();
        publisher.publishNextBatch();

        assertThat(message.getTraceparent()).isEqualTo(TRACEPARENT);
        assertThat(publishedRequests())
                .hasSize(2)
                .allSatisfy(request -> assertThat(request.messageAttributes().get("traceparent").stringValue())
                        .isEqualTo(TRACEPARENT));
    }

    @Test
    void publishNextBatch_shouldSendSameBodyAndEventId_whenFailedPublishIsRetried() {
        var message = messageWithEventId(EVENT_ID);
        givenBatch(message);
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(SdkClientException.create("Unable to execute HTTP request"))
                .thenReturn(PublishResponse.builder().messageId("m-1").build());

        publisher.publishNextBatch();
        publisher.publishNextBatch();

        assertThat(publishedRequests())
                .hasSize(2)
                .extracting(PublishRequest::message)
                .containsOnly(message.getPayload())
                .allSatisfy(body -> assertThat(body).contains("\"eventId\":\"" + EVENT_ID + "\""));
    }

    @Test
    void publishNextBatch_shouldLogPublishedWithEventIdAndAttempt_whenMessageSent() {
        var message = messageWithEventId(EVENT_ID);
        givenBatch(message);
        givenPublishSucceeds();

        publisher.publishNextBatch();

        assertThat(logs.eventsNamed(LogEvent.OUTBOX_MESSAGE_PUBLISHED.name()))
                .singleElement()
                .satisfies(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.INFO);
                    assertThat(LogCapture.fields(event))
                            .containsEntry("eventId", EVENT_ID)
                            .containsEntry("eventType", "ClientChanged")
                            .containsEntry("attempt", 1)
                            .containsKey("outboxMessageId");
                });
    }

    @Test
    void publishNextBatch_shouldLogPublishedWithAttemptTwo_whenMessageSentAfterOneFailure() {
        givenBatch(messageWithAttempts(1));
        givenPublishSucceeds();

        publisher.publishNextBatch();

        assertThat(logs.eventsNamed(LogEvent.OUTBOX_MESSAGE_PUBLISHED.name()))
                .singleElement()
                .satisfies(event -> assertThat(LogCapture.fields(event)).containsEntry("attempt", 2));
    }

    @Test
    void publishNextBatch_shouldLogPublishedWithoutEventIdAndStillSend_whenPayloadHasNoEventId() {
        var message = message("ClientChanged");
        givenBatch(message);
        givenPublishSucceeds();

        publisher.publishNextBatch();

        assertSent(message);
        assertThat(logs.eventsNamed(LogEvent.OUTBOX_MESSAGE_PUBLISHED.name()))
                .singleElement()
                .satisfies(event -> assertThat(LogCapture.fields(event)).doesNotContainKey("eventId"));
    }

    @Test
    void publishNextBatch_shouldLogPublishFailedWithEventId_whenSnsFailureIsTransient() {
        givenBatch(messageWithEventId(EVENT_ID));
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(SdkClientException.create("Unable to execute HTTP request"));

        publisher.publishNextBatch();

        assertThat(logs.eventsNamed(LogEvent.OUTBOX_PUBLISH_FAILED.name()))
                .singleElement()
                .satisfies(event -> assertThat(LogCapture.fields(event)).containsEntry("eventId", EVENT_ID));
    }

    @Test
    void publishNextBatch_shouldLogPublishFailedAndMessageFailedWithEventId_whenSnsRejectsMessage() {
        givenBatch(messageWithEventId(EVENT_ID));
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(snsRefusal(400, "InvalidParameter", "Message too long"));

        publisher.publishNextBatch();

        assertThat(logs.eventsNamed(LogEvent.OUTBOX_PUBLISH_FAILED.name()))
                .singleElement()
                .satisfies(event -> assertThat(LogCapture.fields(event)).containsEntry("eventId", EVENT_ID));
        assertThat(logs.eventsNamed(LogEvent.OUTBOX_MESSAGE_FAILED.name()))
                .singleElement()
                .satisfies(event -> assertThat(LogCapture.fields(event)).containsEntry("eventId", EVENT_ID));
    }

    @Test
    void publishNextBatch_shouldLogPublishFailedWithoutEventId_whenPayloadIsMalformed() {
        givenBatch(new OutboxMessage("ClientChanged", "not json", null));
        when(snsClient.publish(any(PublishRequest.class)))
                .thenThrow(SdkClientException.create("Unable to execute HTTP request"));

        publisher.publishNextBatch();

        assertThat(logs.eventsNamed(LogEvent.OUTBOX_PUBLISH_FAILED.name()))
                .singleElement()
                .satisfies(event -> assertThat(LogCapture.fields(event)).doesNotContainKey("eventId"));
    }

    private void givenPublishSucceeds() {
        when(snsClient.publish(any(PublishRequest.class)))
                .thenReturn(PublishResponse.builder().messageId("m-1").build());
    }

    private List<PublishRequest> publishedRequests() {
        var captor = ArgumentCaptor.forClass(PublishRequest.class);
        verify(snsClient, atLeastOnce()).publish(captor.capture());
        return captor.getAllValues();
    }

    private static OutboxMessage messageWithEventId(String eventId) {
        var payload = "{\"eventId\":\"%s\",\"eventType\":\"ClientChanged\",\"version\":1}".formatted(eventId);
        return new OutboxMessage("ClientChanged", payload, null);
    }

    private static OutboxMessage messageWithTraceparent(String traceparent) {
        return new OutboxMessage("ClientChanged", "{\"eventType\":\"ClientChanged\",\"version\":1}", traceparent);
    }

    private void givenBatch(OutboxMessage... messages) {
        when(outboxRepository.lockDueBatch(any(), eq(BATCH_SIZE))).thenReturn(List.of(messages));
    }

    private static OutboxMessage message(String eventType) {
        var payload = "{\"eventType\":\"%s\",\"version\":1}".formatted(eventType);
        return new OutboxMessage(eventType, payload, null);
    }

    private static OutboxMessage messageWithAttempts(int attempts) {
        var message = message("ClientChanged");
        IntStream.range(0, attempts)
                .forEach(attempt -> message.deferRetry(NOW));
        return message;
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
