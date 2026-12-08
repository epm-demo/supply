package com.platform.supply.event.orderplaced;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.platform.supply.service.order.OrderPlacedRecorder;
import com.platform.supply.service.payload.OrderPlacedPayload;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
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
              "currency": "KZT",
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

    @Captor
    private ArgumentCaptor<OrderPlacedPayload> orderCaptor;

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

    @Test
    void handle_shouldRecordOrderFromPayload_whenEnvelopeIsValid() {
        handler.handle(envelope("OrderPlaced", 1, VALID_PAYLOAD));

        verify(recorder).record(orderCaptor.capture());
        var order = orderCaptor.getValue();
        assertThat(order.sourceOrderId()).isEqualTo(SOURCE_ORDER_ID);
        assertThat(order.clientId()).isEqualTo(CLIENT_ID);
        assertThat(order.currency()).isEqualTo("KZT");
        assertThat(order.lines()).containsExactly(new OrderPlacedPayload.Line(PRODUCT_ID, "box",
                new BigDecimal("12"), new BigDecimal("2"), new BigDecimal("10200.00")));
    }

    @Test
    void handle_shouldRejectAsUnprocessable_whenBodyIsNotJson() {
        assertUnprocessable("not json");
    }

    @Test
    void handle_shouldRejectAsUnprocessable_whenEventTypeIsNotOrderPlaced() {
        assertUnprocessable(envelope("ReportRequested", 1, VALID_PAYLOAD));
    }

    @Test
    void handle_shouldRejectAsUnprocessable_whenVersionUnknown() {
        assertUnprocessable(envelope("OrderPlaced", 2, VALID_PAYLOAD));
    }

    @Test
    void handle_shouldRejectAsUnprocessable_whenPayloadMissing() {
        assertUnprocessable("""
                {"eventId":"%s","eventType":"OrderPlaced","version":1,"occurredAt":"2026-12-07T09:15:30Z"}
                """.formatted(UUID.randomUUID()));
    }

    @Test
    void handle_shouldRejectAsUnprocessable_whenPayloadHasWrongTypes() {
        assertUnprocessable(envelope("OrderPlaced", 1, """
                {"sourceOrderId":"%s","clientId":"not-a-uuid","currency":"KZT","lines":[]}
                """.formatted(SOURCE_ORDER_ID)));
    }

    @Test
    void handle_shouldRejectAsUnprocessable_whenPayloadIsExplicitNull() {
        assertUnprocessable(envelope("OrderPlaced", 1, "null"));
    }

    @Test
    void handle_shouldRejectAsUnprocessable_whenOrderHasNoLines() {
        assertUnprocessable(envelope("OrderPlaced", 1, """
                {"sourceOrderId":"%s","clientId":"%s","currency":"KZT","lines":[]}
                """.formatted(SOURCE_ORDER_ID, CLIENT_ID)));
    }

    @Test
    void handle_shouldRejectAsUnprocessable_whenQuantityNotPositive() {
        assertUnprocessable(envelope("OrderPlaced", 1, VALID_PAYLOAD.replace("\"quantity\": \"2\"",
                "\"quantity\": \"0\"")));
    }

    @Test
    void handle_shouldRejectAsUnprocessable_whenSourceOrderIdBlank() {
        assertUnprocessable(envelope("OrderPlaced", 1, VALID_PAYLOAD.replace(SOURCE_ORDER_ID, " ")));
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

    private void assertUnprocessable(String messageBody) {
        assertThatThrownBy(() -> handler.handle(messageBody)).isInstanceOf(UnprocessableEventException.class);
        verifyNoInteractions(recorder);
    }

    private static String envelope(String eventType, int version, String payload) {
        return """
                {"eventId":"%s","eventType":"%s","version":%d,"occurredAt":"2026-12-07T09:15:30Z","payload":%s}
                """.formatted(UUID.randomUUID(), eventType, version, payload);
    }
}
