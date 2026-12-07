package com.platform.supply.event;

import com.platform.supply.config.ConsumerProperties;
import com.platform.supply.config.SqsQueue;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;

@Slf4j
@Component
@ConditionalOnBooleanProperty("supply.consumer.enabled")
@RequiredArgsConstructor
class OrderPlacedQueueListener implements SmartLifecycle {

    private final SqsClient sqsClient;
    private final SqsQueue queue;
    private final ConsumerProperties properties;
    private final OrderPlacedHandler handler;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile Thread worker;

    @Override
    public void start() {
        if (running.compareAndSet(false, true)) {
            worker = Thread.ofPlatform().name("order-placed-listener").start(this::pollUntilStopped);
        }
    }

    @Override
    public void stop() {
        running.set(false);
    }

    @Override
    public void stop(Runnable callback) {
        stop();
        Thread.ofPlatform().name("order-placed-listener-shutdown").start(() -> awaitWorker(callback));
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    private void awaitWorker(Runnable callback) {
        try {
            worker.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            callback.run();
        }
    }

    private void pollUntilStopped() {
        log.info("Listening for OrderPlaced messages");
        while (running.get()) {
            if (!pollOnce()) {
                pauseBeforeNextPoll();
            }
        }
        log.info("Stopped listening for OrderPlaced");
    }

    private boolean pollOnce() {
        try {
            var messages = receiveMessages();
            messages.forEach(this::process);
            return !messages.isEmpty();
        } catch (RuntimeException e) {
            log.warn("Polling the queue failed, retrying in {}", properties.pollInterval(), e);
            return false;
        }
    }

    private List<Message> receiveMessages() {
        return sqsClient.receiveMessage(request -> request
                        .queueUrl(queue.url())
                        .maxNumberOfMessages(properties.maxMessages())
                        .messageSystemAttributeNames(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT)
                        .waitTimeSeconds(Math.toIntExact(properties.waitTime().toSeconds())))
                .messages();
    }

    private void process(Message message) {
        if (hasExceededMaxReceives(message)) {
            log.error("Message {} was received more than {} times without success, discarding it", message.messageId(), properties.maxReceives());
            delete(message);
        } else if (isSettled(message)) {
            delete(message);
        }
    }

    private boolean hasExceededMaxReceives(Message message) {
        return Optional.ofNullable(message.attributes().get(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT))
                .map(Integer::parseInt)
                .filter(receiveCount -> receiveCount > properties.maxReceives())
                .isPresent();
    }

    private boolean isSettled(Message message) {
        try {
            handler.handle(message.body());
            return true;
        } catch (UnprocessableEventException e) {
            log.warn("Discarding message {}: {}", message.messageId(), e.getMessage());
            return true;
        } catch (RuntimeException e) {
            log.error("Message {} failed and is left for redelivery", message.messageId(), e);
            return false;
        }
    }

    private void delete(Message message) {
        try {
            sqsClient.deleteMessage(request -> request.queueUrl(queue.url()).receiptHandle(message.receiptHandle()));
        } catch (SdkException e) {
            log.warn("Deleting message {} failed, it will be redelivered", message.messageId(), e);
        }
    }

    private void pauseBeforeNextPoll() {
        try {
            Thread.sleep(properties.pollInterval());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            running.set(false);
        }
    }
}
