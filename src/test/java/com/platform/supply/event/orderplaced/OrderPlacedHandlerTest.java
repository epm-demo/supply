package com.platform.supply.event.orderplaced;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.platform.supply.service.order.OrderPlacedRecorder;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class OrderPlacedHandlerTest {

    private static final String SOURCE_ORDER_ID = "SF-2026-000318";
    private static final UUID CLIENT_ID = UUID.fromString("5d2b7e64-0c1f-4a8e-b3f9-7a6c2e9d1b40");
    private static final UUID PRODUCT_ID = UUID.fromString("3c8a1f52-7d4e-4b19-a6c2-8e0f5d3b7a91");
    private static final String VALID_PAYLOAD = """
            {
              "sourceOrderId": "%s",
              "clientId": "%s",
              "lines": [
                {
                  "productId": "%s",
                  "unitName": "box",
                  "coefficient": "12",
                  "quantity": "2",
                  "unitPrice": "10200.00"
                }
              ]
            }
            """.formatted(SOURCE_ORDER_ID, CLIENT_ID, PRODUCT_ID);

    private static ValidatorFactory validatorFactory;

    @Mock
    private OrderPlacedRecorder recorder;

    private OrderPlacedHandler handler;

    @BeforeAll
    static void createValidatorFactory() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
    }

    @AfterAll
    static void closeValidatorFactory() {
        validatorFactory.close();
    }

    @BeforeEach
    void setUp() {
        handler = new OrderPlacedHandler(JsonMapper.builder().build(), validatorFactory.getValidator(), recorder);
    }

    @ParameterizedTest
    @MethodSource("unprocessableBodies")
    void handle_shouldRejectAsUnprocessableWithoutRecording_whenMessageInvalid(String messageBody) {
        assertThatThrownBy(() -> handler.handle(messageBody)).isInstanceOf(UnprocessableEventException.class);
        verifyNoInteractions(recorder);
    }

    @Test
    void handle_shouldTreatAsDuplicate_whenConcurrentInsertOfSameSourceOrderFails() {
        doThrow(new DataIntegrityViolationException("duplicate source_order_id"))
                .when(recorder)
                .record(any());
        when(recorder.isRecorded(SOURCE_ORDER_ID)).thenReturn(true);

        assertThatCode(() -> handler.handle(envelope("OrderPlaced", 1, VALID_PAYLOAD))).doesNotThrowAnyException();
    }

    @Test
    void handle_shouldRethrowIntegrityViolation_whenOrderWasNotStoredByAnotherConsumer() {
        doThrow(new DataIntegrityViolationException("constraint"))
                .when(recorder)
                .record(any());
        when(recorder.isRecorded(SOURCE_ORDER_ID)).thenReturn(false);

        assertThatThrownBy(() -> handler.handle(envelope("OrderPlaced", 1, VALID_PAYLOAD)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void handle_shouldPropagateFailureUnchanged_whenRecorderFailsUnexpectedly() {
        var failure = new DataAccessResourceFailureException("connection refused");
        doThrow(failure)
                .when(recorder)
                .record(any());

        assertThatThrownBy(() -> handler.handle(envelope("OrderPlaced", 1, VALID_PAYLOAD))).isSameAs(failure);
    }

    private static Stream<Named<String>> unprocessableBodies() {
        return Stream.of(
                Named.of("not JSON", "not json"),
                Named.of("other event type", envelope("ReportRequested", 1, VALID_PAYLOAD)),
                Named.of("unknown version", envelope("OrderPlaced", 2, VALID_PAYLOAD)),
                Named.of("payload missing", """
                        {"eventId":"%s","eventType":"OrderPlaced","version":1,"occurredAt":"2026-12-07T09:15:30Z"}
                        """.formatted(UUID.randomUUID())),
                Named.of("wrong types", envelope("OrderPlaced", 1, """
                        {"sourceOrderId":"%s","clientId":"not-a-uuid","lines":[]}
                        """.formatted(SOURCE_ORDER_ID))),
                Named.of("null payload", envelope("OrderPlaced", 1, "null")),
                Named.of("no lines", envelope("OrderPlaced", 1, """
                        {"sourceOrderId":"%s","clientId":"%s","lines":[]}
                        """.formatted(SOURCE_ORDER_ID, CLIENT_ID))),
                Named.of("blank sourceOrderId", envelope("OrderPlaced", 1, VALID_PAYLOAD.replace(SOURCE_ORDER_ID, " "))),
                Named.of("zero quantity", withLineField("quantity", "2", "0")),
                Named.of("quantity with four decimals", withLineField("quantity", "2", "1.2345")),
                Named.of("coefficient with ten integer digits", withLineField("coefficient", "12", "1234567890")),
                Named.of("unit price with three decimals", withLineField("unitPrice", "10200.00", "1.234")),
                Named.of("negative unit price", withLineField("unitPrice", "10200.00", "-1.00")));
    }

    private static String withLineField(String field, String validValue, String invalidValue) {
        return envelope("OrderPlaced", 1, VALID_PAYLOAD.replace("\"%s\": \"%s\"".formatted(field, validValue),
                "\"%s\": \"%s\"".formatted(field, invalidValue)));
    }

    private static String envelope(String eventType, int version, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","version":%d,"occurredAt":"2026-12-07T09:15:30Z","payload":%s}
                """.formatted(UUID.randomUUID(), eventType, version, payload);
    }
}
