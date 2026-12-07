package com.platform.supply.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.supply.config.ConsumerProperties;
import com.platform.supply.config.SqsQueue;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.DeleteMessageResponse;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;

@ExtendWith(MockitoExtension.class)
class OrderPlacedQueueListenerTest {

    private static final String QUEUE_URL = "http://localhost:4566/000000000000/supply";
    private static final int MAX_RECEIVES = 5;
    private static final long VERIFY_TIMEOUT_MILLIS = 2000;
    private static final ReceiveMessageResponse EMPTY_RESPONSE = ReceiveMessageResponse.builder().build();

    @Mock
    private SqsClient sqsClient;

    @Mock
    private OrderPlacedHandler handler;

    private OrderPlacedQueueListener listener;

    @BeforeEach
    void setUp() {
        var properties = new ConsumerProperties(true, Duration.ofMillis(10), 10, Duration.ZERO, MAX_RECEIVES);
        listener = new OrderPlacedQueueListener(sqsClient, new SqsQueue(QUEUE_URL), properties, handler);
        lenient().when(sqsClient.deleteMessage(anyDeleteRequest()))
                .thenReturn(DeleteMessageResponse.builder().build());
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        stopAndAwait();
    }

    @Test
    void start_shouldDeleteMessage_whenHandlerSucceeds() throws InterruptedException {
        givenReceived(message("m-1", "1"));

        runUntilHandled("m-1");

        assertThat(deletedReceiptHandles()).containsExactly("rh-m-1");
    }

    @Test
    void start_shouldDeleteMessage_whenMessageUnprocessable() throws InterruptedException {
        givenReceived(message("m-1", "1"));
        doThrow(new UnprocessableEventException("Unsupported event")).when(handler).handle(body("m-1"));

        runUntilHandled("m-1");

        assertThat(deletedReceiptHandles()).containsExactly("rh-m-1");
    }

    @Test
    void start_shouldLeaveMessageForRedelivery_whenHandlerFails() throws InterruptedException {
        givenReceived(message("m-1", "1"));
        doThrow(new IllegalStateException("database down")).when(handler).handle(body("m-1"));

        runUntilHandled("m-1");

        verify(sqsClient, never()).deleteMessage(anyDeleteRequest());
    }

    @Test
    void start_shouldProcessRemainingMessages_whenOneMessageFails() throws InterruptedException {
        givenReceived(message("m-1", "1"), message("m-2", "1"));
        doThrow(new IllegalStateException("database down")).when(handler).handle(body("m-1"));

        runUntilHandled("m-2");

        verify(handler).handle(body("m-1"));
        assertThat(deletedReceiptHandles()).containsExactly("rh-m-2");
    }

    @Test
    void start_shouldDeleteWithoutHandling_whenReceivedMoreThanMaxReceives() throws InterruptedException {
        givenReceived(message("m-1", String.valueOf(MAX_RECEIVES + 1)), message("m-2", "1"));

        runUntilHandled("m-2");

        verify(handler, never()).handle(body("m-1"));
        assertThat(deletedReceiptHandles()).containsExactly("rh-m-1", "rh-m-2");
    }

    @Test
    void start_shouldStillHandleMessage_whenReceivedExactlyMaxReceives() throws InterruptedException {
        givenReceived(message("m-1", String.valueOf(MAX_RECEIVES)));

        runUntilHandled("m-1");

        assertThat(deletedReceiptHandles()).containsExactly("rh-m-1");
    }

    @Test
    void start_shouldProcessRemainingMessages_whenDeleteFails() throws InterruptedException {
        givenReceived(message("m-1", "1"), message("m-2", "1"));
        doThrow(SdkClientException.create("connection reset"))
                .doReturn(DeleteMessageResponse.builder().build())
                .when(sqsClient).deleteMessage(anyDeleteRequest());

        runUntilHandled("m-2");

        assertThat(deletedReceiptHandles()).containsExactly("rh-m-1", "rh-m-2");
    }

    @Test
    void start_shouldKeepPolling_whenReceiveFails() throws InterruptedException {
        when(sqsClient.receiveMessage(anyReceiveRequest()))
                .thenThrow(SdkClientException.create("connection refused"))
                .thenReturn(response(message("m-1", "1")), EMPTY_RESPONSE);

        runUntilHandled("m-1");

        assertThat(deletedReceiptHandles()).containsExactly("rh-m-1");
    }

    @Test
    void start_shouldRequestReceiveCountFromQueue_whenPolling() throws InterruptedException {
        givenReceived(message("m-1", "1"));

        runUntilHandled("m-1");

        var request = firstReceiveRequest();
        assertThat(request.queueUrl()).isEqualTo(QUEUE_URL);
        assertThat(request.messageSystemAttributeNames())
                .contains(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT);
    }

    @Test
    void stop_shouldReportNotRunning_whenStopped() throws InterruptedException {
        lenient().when(sqsClient.receiveMessage(anyReceiveRequest())).thenReturn(EMPTY_RESPONSE);
        listener.start();

        stopAndAwait();

        assertThat(listener.isRunning()).isFalse();
    }

    private void givenReceived(Message... messages) {
        when(sqsClient.receiveMessage(anyReceiveRequest()))
                .thenReturn(response(messages), EMPTY_RESPONSE);
    }

    private void runUntilHandled(String lastMessageId) throws InterruptedException {
        listener.start();
        verify(handler, timeout(VERIFY_TIMEOUT_MILLIS)).handle(body(lastMessageId));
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

    @SuppressWarnings("unchecked")
    private List<String> deletedReceiptHandles() {
        var captor = ArgumentCaptor.forClass(Consumer.class);
        verify(sqsClient, atLeastOnce()).deleteMessage((Consumer<DeleteMessageRequest.Builder>) captor.capture());
        return captor.getAllValues().stream()
                .map(consumer -> {
                    var builder = DeleteMessageRequest.builder();
                    ((Consumer<DeleteMessageRequest.Builder>) consumer).accept(builder);
                    return builder.build().receiptHandle();
                })
                .toList();
    }

    @SuppressWarnings("unchecked")
    private ReceiveMessageRequest firstReceiveRequest() {
        var captor = ArgumentCaptor.forClass(Consumer.class);
        verify(sqsClient, atLeastOnce()).receiveMessage((Consumer<ReceiveMessageRequest.Builder>) captor.capture());
        var builder = ReceiveMessageRequest.builder();
        ((Consumer<ReceiveMessageRequest.Builder>) captor.getAllValues().getFirst()).accept(builder);
        return builder.build();
    }

    @SuppressWarnings("unchecked")
    private static Consumer<DeleteMessageRequest.Builder> anyDeleteRequest() {
        return any(Consumer.class);
    }

    @SuppressWarnings("unchecked")
    private static Consumer<ReceiveMessageRequest.Builder> anyReceiveRequest() {
        return any(Consumer.class);
    }

    private static ReceiveMessageResponse response(Message... messages) {
        return ReceiveMessageResponse.builder().messages(messages).build();
    }

    private static Message message(String messageId, String receiveCount) {
        return Message.builder()
                .messageId(messageId)
                .receiptHandle("rh-" + messageId)
                .body(body(messageId))
                .attributes(Map.of(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT, receiveCount))
                .build();
    }

    private static String body(String messageId) {
        return "{\"eventType\":\"OrderPlaced\",\"id\":\"%s\"}".formatted(messageId);
    }
}
