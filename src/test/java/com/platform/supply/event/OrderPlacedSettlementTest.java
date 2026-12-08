package com.platform.supply.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.platform.supply.config.ConsumerProperties;
import com.platform.supply.config.SqsQueue;
import com.platform.supply.service.OrderPlacedRecorder;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.DeleteMessageResponse;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class OrderPlacedSettlementTest {

    private static final String QUEUE_URL = "http://localhost:4566/000000000000/supply";
    private static final long VERIFY_TIMEOUT_MILLIS = 2000;
    private static final String SOURCE_ORDER_ID = "SF-2026-000318";
    private static final UUID CLIENT_ID = UUID.fromString("5d2b7e64-0c1f-4a8e-b3f9-7a6c2e9d1b40");
    private static final UUID PRODUCT_ID = UUID.fromString("3c8a1f52-7d4e-4b19-a6c2-8e0f5d3b7a91");
    private static final String VALID_PAYLOAD = """
            {"sourceOrderId":"%s","clientId":"%s","currency":"KZT","lines":[\
            {"productId":"%s","unitName":"box","coefficient":"12","quantity":"2","unitPrice":"10200.00"}]}
            """.formatted(SOURCE_ORDER_ID, CLIENT_ID, PRODUCT_ID).strip();

    private static ValidatorFactory validatorFactory;

    @Mock
    private SqsClient sqsClient;

    @Mock
    private OrderPlacedRecorder recorder;

    private OrderPlacedQueueListener listener;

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
        var handler = new OrderPlacedHandler(JsonMapper.builder().build(),
                validatorFactory.getValidator(), recorder);
        var properties = new ConsumerProperties(true, Duration.ofMillis(10), 10, Duration.ZERO);
        listener = new OrderPlacedQueueListener(sqsClient, new SqsQueue(QUEUE_URL), properties, handler);
        lenient().when(sqsClient.deleteMessage(anyDeleteRequest()))
                .thenReturn(DeleteMessageResponse.builder().build());
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        stopAndAwait();
    }

    @Test
    void start_shouldLeaveMessageOnQueue_whenRecorderFailsUnexpectedly() throws InterruptedException {
        givenReceived(envelope(VALID_PAYLOAD));
        doThrow(new DataAccessResourceFailureException("connection refused")).when(recorder).record(any());

        runUntilPolledAgain();

        verify(recorder).record(any());
        verify(sqsClient, never()).deleteMessage(anyDeleteRequest());
    }

    @Test
    void start_shouldLeaveMessageOnQueue_whenBodyUnreadable() throws InterruptedException {
        givenReceived("not an event");

        runUntilPolledAgain();

        verify(sqsClient, never()).deleteMessage(anyDeleteRequest());
    }

    @Test
    void start_shouldLeaveMessageOnQueue_whenPayloadFailsValidation() throws InterruptedException {
        givenReceived(envelope("""
                {"sourceOrderId":"%s","clientId":"%s","currency":"KZT","lines":[]}
                """.formatted(SOURCE_ORDER_ID, CLIENT_ID).strip()));

        runUntilPolledAgain();

        verify(sqsClient, never()).deleteMessage(anyDeleteRequest());
        verifyNoInteractions(recorder);
    }

    private void givenReceived(String body) {
        var message = Message.builder().messageId("m-1").receiptHandle("rh-m-1").body(body).build();
        when(sqsClient.receiveMessage(anyReceiveRequest()))
                .thenReturn(ReceiveMessageResponse.builder().messages(message).build(),
                        ReceiveMessageResponse.builder().build());
    }

    private void runUntilPolledAgain() throws InterruptedException {
        listener.start();
        verify(sqsClient, timeout(VERIFY_TIMEOUT_MILLIS).atLeast(2)).receiveMessage(anyReceiveRequest());
        stopAndAwait();
    }

    private void stopAndAwait() throws InterruptedException {
        if (!listener.isRunning()) {
            return;
        }
        var stopped = new CountDownLatch(1);
        listener.stop(stopped::countDown);
        assertThat(stopped.await(VERIFY_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)).isTrue();
    }

    private static String envelope(String payload) {
        return """
                {"eventId":"%s","eventType":"OrderPlaced","version":1,"occurredAt":"2026-12-07T09:15:30Z","payload":%s}
                """.formatted(UUID.randomUUID(), payload).strip();
    }

    @SuppressWarnings("unchecked")
    private static Consumer<DeleteMessageRequest.Builder> anyDeleteRequest() {
        return any(Consumer.class);
    }

    @SuppressWarnings("unchecked")
    private static Consumer<ReceiveMessageRequest.Builder> anyReceiveRequest() {
        return any(Consumer.class);
    }
}
