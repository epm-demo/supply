package com.platform.supply.event.orderplaced;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class OrderPlacedQueueListenerTest {

    private static final String BODY = "{\"eventType\":\"OrderPlaced\"}";

    @Mock
    private OrderPlacedHandler handler;

    @InjectMocks
    private OrderPlacedQueueListener listener;

    @Test
    void onMessage_shouldDelegateBodyToHandler_whenMessageReceived() {
        listener.onMessage(BODY);

        verify(handler).handle(BODY);
    }

    @Test
    void onMessage_shouldRethrowUnprocessable_whenHandlerRejectsMessage() {
        var failure = new UnprocessableEventException("Unsupported event");
        doThrow(failure)
                .when(handler)
                .handle(BODY);

        assertThatThrownBy(() -> listener.onMessage(BODY)).isSameAs(failure);
    }

    @Test
    void onMessage_shouldRethrowFailure_whenHandlerFailsUnexpectedly() {
        var failure = new IllegalStateException("database down");
        doThrow(failure)
                .when(handler)
                .handle(BODY);

        assertThatThrownBy(() -> listener.onMessage(BODY)).isSameAs(failure);
    }

    @Test
    void onMessage_shouldLogJacksonCauseWithoutPayload_whenJsonIsMalformed(CapturedOutput output) {
        var malformedBody = "{\"email\":\"jane.doe@example.com\", \"items\": [1, 2";
        var jacksonCause = parseFailure(malformedBody);
        doThrow(new UnprocessableEventException("Message body is not a valid event envelope", jacksonCause))
                .when(handler)
                .handle(malformedBody);

        assertThatThrownBy(() -> listener.onMessage(malformedBody)).isInstanceOf(UnprocessableEventException.class);

        assertThat(output.getAll())
                .contains(jacksonCause.getClass().getName())
                .doesNotContain("jane.doe@example.com");
    }

    private static JacksonException parseFailure(String body) {
        return catchThrowableOfType(JacksonException.class, () -> JsonMapper.builder().build().readTree(body));
    }
}
