package com.platform.supply.event.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.config.OutboxProperties;
import com.platform.supply.config.messaging.SnsTopic;
import com.platform.supply.repositories.OutboxMessageRepository;
import com.platform.supply.support.DatabaseFixture.OutboxRow;
import com.platform.supply.support.DatabaseFixture.OutboxState;
import com.platform.supply.support.IntegrationTest;
import com.platform.supply.support.MessageBus;
import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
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
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sqs.model.Message;

class OutboxPublisherIT extends IntegrationTest {

    private static final String PRODUCT_CHANGED = "ProductChanged";
    private static final int CONCURRENT_ROW_COUNT = 200;
    private static final Duration CONCURRENCY_TIMEOUT = Duration.ofSeconds(10);
    private static final String MISSING_TOPIC_ARN = "arn:aws:sns:us-east-1:000000000000:missing-topic";
    private static final int SNS_MAX_MESSAGE_BYTES = 262_144;

    @Autowired
    private OutboxPublisher publisher;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private OutboxMessageRepository outboxRepository;

    @Autowired
    private SnsClient snsClient;

    @Autowired
    private OutboxProperties properties;

    @Autowired
    private Clock clock;

    @Test
    void publishNextBatch_shouldMarkRowFailed_whenSnsRefusesMessageAsTooLong() {
        var outboxId = database.insertOutbox(PRODUCT_CHANGED, oversizedEnvelope(), OutboxState.UNSENT);

        publisher.publishNextBatch();

        var delivery = database.outboxDelivery(outboxId);
        assertThat(delivery.failedAt()).isPresent();
        assertThat(delivery.sentAt()).isEmpty();
        assertThat(delivery.nextAttemptAt()).isEmpty();
    }

    @Test
    void publishNextBatch_shouldKeepRowPendingAndScheduleRetry_whenTopicDoesNotExist() {
        var outboxId = database.insertOutbox(PRODUCT_CHANGED, envelope(UUID.randomUUID()), OutboxState.UNSENT);
        var publisherToMissingTopic = new OutboxPublisher(outboxRepository, snsClient, new SnsTopic(MISSING_TOPIC_ARN),
                properties, clock);
        var attemptedAt = clock.instant();

        new TransactionTemplate(transactionManager).executeWithoutResult(
                status -> publisherToMissingTopic.publishNextBatch());

        var delivery = database.outboxDelivery(outboxId);
        assertThat(delivery.attempts()).isEqualTo(1);
        assertThat(delivery.failedAt()).isEmpty();
        assertThat(delivery.sentAt()).isEmpty();
        assertThat(delivery.nextAttemptAt()).get()
                .satisfies(next -> assertThat(next).isAfterOrEqualTo(
                        attemptedAt.plus(properties.retry().initialDelay()).truncatedTo(ChronoUnit.MILLIS)));
    }

    @Test
    void publishNextBatch_shouldSendEachRowOnce_whenTwoPublishersRunConcurrently() {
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

    private static String oversizedEnvelope() {
        return """
                {"eventId":"%s","eventType":"ProductChanged","version":1,"occurredAt":"2026-12-07T09:15:30Z",\
                "payload":{"name":"%s"}}
                """.formatted(UUID.randomUUID(), "x".repeat(SNS_MAX_MESSAGE_BYTES)).strip();
    }

    private static String envelope(UUID eventId) {
        return """
                {"eventId":"%s","eventType":"ProductChanged","version":1,"occurredAt":"2026-12-07T09:15:30Z",\
                "payload":{"productId":"%s","externalId":"SKU-1001","name":"Sunflower oil 1 L",\
                "productVersion":1,"units":[],"prices":[]}}
                """.formatted(eventId, UUID.randomUUID()).strip();
    }
}
