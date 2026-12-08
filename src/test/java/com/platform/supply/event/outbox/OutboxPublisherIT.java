package com.platform.supply.event.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.support.DatabaseFixture.OutboxRow;
import com.platform.supply.support.DatabaseFixture.OutboxState;
import com.platform.supply.support.IntegrationTest;
import com.platform.supply.support.MessageBus;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.services.sqs.model.Message;

class OutboxPublisherIT extends IntegrationTest {

    private static final String PRODUCT_CHANGED = "ProductChanged";
    private static final int CONCURRENT_ROW_COUNT = 200;
    private static final Duration CONCURRENCY_TIMEOUT = Duration.ofSeconds(10);

    @Autowired
    private OutboxPublisher publisher;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void publish_shouldDeliverEventToTopic_whenRowUnsent() {
        var envelope = envelope(UUID.randomUUID());
        database.insertOutbox(PRODUCT_CHANGED, envelope, OutboxState.UNSENT);

        publisher.publishNextBatch();

        assertThat(bus.receiveAll(MessageBus.STOREFRONT_QUEUE))
                .singleElement()
                .satisfies(message -> {
                    assertThat(message.messageAttributes().get(MessageBus.EVENT_TYPE_ATTRIBUTE).stringValue())
                            .isEqualTo(PRODUCT_CHANGED);
                    assertThat(json(message.body())).isEqualTo(json(envelope));
                });
    }

    @Test
    void publish_shouldMarkRowSent_whenDelivered() {
        database.insertOutbox(PRODUCT_CHANGED, envelope(UUID.randomUUID()), OutboxState.UNSENT);

        publisher.publishNextBatch();

        assertThat(database.outboxRows())
                .singleElement()
                .satisfies(row -> assertThat(row.sentAt()).isPresent());
    }

    @Test
    void publish_shouldRouteEventOnlyToSubscribedQueues_whenRowUnsent() {
        database.insertOutbox(PRODUCT_CHANGED, envelope(UUID.randomUUID()), OutboxState.UNSENT);

        publisher.publishNextBatch();

        assertThat(bus.receiveAll(MessageBus.NOTIFICATION_QUEUE)).isEmpty();
        assertThat(bus.receiveAll(MessageBus.REPORT_QUEUE)).isEmpty();
    }

    @Test
    void publish_shouldSkipRows_whenAlreadySentOrFailed() {
        database.insertOutbox(PRODUCT_CHANGED, envelope(UUID.randomUUID()), OutboxState.SENT);
        database.insertOutbox(PRODUCT_CHANGED, envelope(UUID.randomUUID()), OutboxState.FAILED);

        publisher.publishNextBatch();

        assertThat(bus.receiveAll(MessageBus.STOREFRONT_QUEUE)).isEmpty();
    }

    @Test
    void publish_shouldSendEachRowOnce_whenTwoPublishersRunConcurrently() {
        var eventIds = IntStream.range(0, CONCURRENT_ROW_COUNT)
                .mapToObj(index -> UUID.randomUUID())
                .toList();
        eventIds.forEach(eventId -> database.insertOutbox(PRODUCT_CHANGED, envelope(eventId), OutboxState.UNSENT));
        var firstBatchLocked = new CountDownLatch(1);
        var releaseFirstPublisher = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> publishBatchAndHoldLocks(firstBatchLocked, releaseFirstPublisher));
            try {
                awaitLatch(firstBatchLocked);
                var second = executor.submit(this::publishUntilDrained);

                assertThat(second).succeedsWithin(CONCURRENCY_TIMEOUT);
                assertThat(first).isNotDone();
            } finally {
                releaseFirstPublisher.countDown();
            }
            assertThat(first).succeedsWithin(CONCURRENCY_TIMEOUT);
        }

        var deliveredEventIds = bus.receiveAll(MessageBus.STOREFRONT_QUEUE)
                .stream()
                .map(this::eventId)
                .toList();
        assertThat(deliveredEventIds)
                .hasSize(CONCURRENT_ROW_COUNT)
                .containsExactlyInAnyOrderElementsOf(eventIds);
        assertThat(database.outboxRows())
                .map(OutboxRow::sentAt)
                .allMatch(Optional::isPresent);
    }

    private void publishBatchAndHoldLocks(CountDownLatch batchLocked, CountDownLatch release) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            publisher.publishNextBatch();
            batchLocked.countDown();
            awaitLatch(release);
        });
    }

    private void publishUntilDrained() {
        boolean hasMore;
        do {
            hasMore = publisher.publishNextBatch();
        } while (hasMore);
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            if (!latch.await(CONCURRENCY_TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
                throw new IllegalStateException("The other publisher did not reach the expected step");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the other publisher", e);
        }
    }

    private UUID eventId(Message message) {
        return UUID.fromString(json(message.body()).path("eventId").asString());
    }

    private static String envelope(UUID eventId) {
        return """
                {"eventId":"%s","eventType":"ProductChanged","version":1,"occurredAt":"2026-12-07T09:15:30Z",\
                "payload":{"productId":"%s","externalId":"SKU-1001","name":"Sunflower oil 1 L","active":true,\
                "productVersion":1,"units":[],"prices":[]}}
                """.formatted(eventId, UUID.randomUUID()).strip();
    }
}
