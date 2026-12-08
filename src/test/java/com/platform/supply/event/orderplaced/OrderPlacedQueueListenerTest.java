package com.platform.supply.event.orderplaced;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.doThrow;

import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class OrderPlacedQueueListenerTest {

    private static final String BODY = "{\"eventType\":\"OrderPlaced\"}";

    @Mock
    private OrderPlacedHandler handler;

    @InjectMocks
    private OrderPlacedQueueListener listener;

    @ParameterizedTest
    @MethodSource("handlerFailures")
    void onMessage_shouldRethrowSoMessageStaysOnQueue_whenHandlerFails(RuntimeException failure) {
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

    private static Stream<Named<RuntimeException>> handlerFailures() {
        return Stream.of(
                Named.of("unprocessable", new UnprocessableEventException("Unsupported event")),
                Named.of("unexpected", new IllegalStateException("database down")));
    }

    private static JacksonException parseFailure(String body) {
        return catchThrowableOfType(JacksonException.class, () -> JsonMapper.builder().build().readTree(body));
    }
}
