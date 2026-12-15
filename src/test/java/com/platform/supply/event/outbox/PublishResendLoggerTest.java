package com.platform.supply.event.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import com.platform.supply.fixture.LogCapture;
import com.platform.supply.logging.LogEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import software.amazon.awssdk.core.interceptor.Context;
import software.amazon.awssdk.core.interceptor.ExecutionAttributes;
import software.amazon.awssdk.http.SdkHttpFullRequest;
import software.amazon.awssdk.http.SdkHttpMethod;
import software.amazon.awssdk.http.SdkHttpRequest;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sns.model.SubscribeRequest;
import tools.jackson.databind.json.JsonMapper;

class PublishResendLoggerTest {

    private static final String RETRY_HEADER = "amz-sdk-request";
    private static final String EVENT_ID = "5b1f0c2e-0000-4000-8000-000000000001";

    private final PublishResendLogger resendLogger = new PublishResendLogger(
            new EventIdReader(JsonMapper.builder().build()));
    private LogCapture logs;

    @BeforeEach
    void captureLogs() {
        logs = LogCapture.of(PublishResendLogger.class);
    }

    @AfterEach
    void releaseLogs() {
        logs.close();
    }

    @ParameterizedTest
    @CsvSource({"2, 3", "3, 3", "10, 10"})
    void beforeTransmission_shouldLogResendWarning_whenPublishAttemptIsAboveFirst(int attempt, int max) {
        var context = contextOf(publishRequest("{\"eventId\":\"" + EVENT_ID + "\"}"), headerRequest(attempt, max));

        resendLogger.beforeTransmission(context, new ExecutionAttributes());

        assertThat(logs.eventsNamed(LogEvent.OUTBOX_PUBLISH_RESEND.name()))
                .singleElement()
                .satisfies(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.WARN);
                    assertThat(LogCapture.fields(event))
                            .containsEntry("eventId", EVENT_ID)
                            .containsEntry("eventType", "ClientChanged")
                            .containsEntry("attempt", attempt)
                            .containsEntry("max", max);
                });
    }

    @Test
    void beforeTransmission_shouldLogNothing_whenPublishAttemptIsFirst() {
        var context = contextOf(publishRequest("{\"eventId\":\"" + EVENT_ID + "\"}"), headerRequest(1, 3));

        resendLogger.beforeTransmission(context, new ExecutionAttributes());

        assertThat(logs.events()).isEmpty();
    }

    @Test
    void beforeTransmission_shouldLogNothing_whenRequestIsNotPublish() {
        var context = contextOf(SubscribeRequest.builder().build(), headerRequest(2, 3));

        resendLogger.beforeTransmission(context, new ExecutionAttributes());

        assertThat(logs.events()).isEmpty();
    }

    @Test
    void beforeTransmission_shouldLogNothing_whenRetryHeaderIsMissing() {
        var context = contextOf(publishRequest("{\"eventId\":\"" + EVENT_ID + "\"}"), plainRequest());

        resendLogger.beforeTransmission(context, new ExecutionAttributes());

        assertThat(logs.events()).isEmpty();
    }

    @Test
    void beforeTransmission_shouldLogNothing_whenRetryHeaderIsMalformed() {
        var request = plainRequest().toBuilder().putHeader(RETRY_HEADER, "ttl=20261212T100000Z").build();
        var context = contextOf(publishRequest("{\"eventId\":\"" + EVENT_ID + "\"}"), request);

        resendLogger.beforeTransmission(context, new ExecutionAttributes());

        assertThat(logs.events()).isEmpty();
    }

    @Test
    void beforeTransmission_shouldOmitEventId_whenPayloadHasNoReadableEventId() {
        var context = contextOf(publishRequest("not json"), headerRequest(2, 3));

        resendLogger.beforeTransmission(context, new ExecutionAttributes());

        assertThat(logs.eventsNamed(LogEvent.OUTBOX_PUBLISH_RESEND.name()))
                .singleElement()
                .satisfies(event -> assertThat(LogCapture.fields(event))
                        .doesNotContainKey("eventId")
                        .containsEntry("attempt", 2));
    }

    @Test
    void beforeTransmission_shouldNotThrow_whenAttemptNumberOverflowsInteger() {
        var context = contextOf(publishRequest("{\"eventId\":\"" + EVENT_ID + "\"}"),
                plainRequest().toBuilder().putHeader(RETRY_HEADER, "attempt=99999999999; max=3").build());

        assertThatCode(() -> resendLogger.beforeTransmission(context, new ExecutionAttributes()))
                .doesNotThrowAnyException();
        assertThat(logs.eventsNamed(LogEvent.OUTBOX_PUBLISH_RESEND.name())).isEmpty();
    }

    @Test
    void beforeTransmission_shouldOmitEventType_whenAttributeIsMissing() {
        var request = PublishRequest.builder().message("{\"eventId\":\"" + EVENT_ID + "\"}").build();
        var context = contextOf(request, headerRequest(2, 3));

        resendLogger.beforeTransmission(context, new ExecutionAttributes());

        assertThat(logs.eventsNamed(LogEvent.OUTBOX_PUBLISH_RESEND.name()))
                .singleElement()
                .satisfies(event -> assertThat(LogCapture.fields(event))
                        .doesNotContainKey("eventType")
                        .containsEntry("eventId", EVENT_ID));
    }

    private static Context.BeforeTransmission contextOf(
            software.amazon.awssdk.core.SdkRequest request, SdkHttpRequest httpRequest) {
        var context = mock(Context.BeforeTransmission.class);
        when(context.request()).thenReturn(request);
        when(context.httpRequest()).thenReturn(httpRequest);
        return context;
    }

    private static PublishRequest publishRequest(String message) {
        return PublishRequest.builder()
                .message(message)
                .messageAttributes(java.util.Map.of("eventType",
                        MessageAttributeValue.builder().dataType("String").stringValue("ClientChanged").build()))
                .build();
    }

    private static SdkHttpFullRequest plainRequest() {
        return SdkHttpFullRequest.builder()
                .method(SdkHttpMethod.POST)
                .uri(java.net.URI.create("https://sns.us-east-1.amazonaws.com"))
                .build();
    }

    private static SdkHttpRequest headerRequest(int attempt, int max) {
        return plainRequest().toBuilder()
                .putHeader(RETRY_HEADER, "attempt=%d; max=%d".formatted(attempt, max))
                .build();
    }
}
