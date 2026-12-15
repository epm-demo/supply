package com.platform.supply.event.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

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
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sqs.model.Message;

@ExtendWith(OutputCaptureExtension.class)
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

    @Autowired
    private EventIdReader eventIdReader;

    @Autowired
    private SnsTopic topic;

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
        var publisherToMissingTopic = new OutboxPublisher(outboxRepository, snsClient,
                eventIdReader, new SnsTopic(MISSING_TOPIC_ARN), properties, clock);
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
    void publishNextBatch_shouldDeliverSameBodyAndEventId_whenFailedPublishIsRetried() {
        var eventId = UUID.randomUUID();
        var outboxId = database.insertOutbox(PRODUCT_CHANGED, envelope(eventId), OutboxState.UNSENT);
        var flakySns = spy(snsClient);
        doThrow(SdkClientException.create("Unable to execute HTTP request"))
                .doCallRealMethod()
                .when(flakySns)
                .publish(any(PublishRequest.class));
        var firstRun = publisherUsing(flakySns, clock);
        var laterRun = publisherUsing(flakySns, Clock.offset(clock, properties.retry().maxDelay().plusMinutes(1)));

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> firstRun.publishNextBatch());
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> laterRun.publishNextBatch());

        var requests = ArgumentCaptor.forClass(PublishRequest.class);
        verify(flakySns, times(2)).publish(requests.capture());
        var sentBodies = requests.getAllValues().stream().map(PublishRequest::message).toList();
        assertThat(sentBodies).hasSize(2).containsOnly(sentBodies.getFirst());
        assertThat(json(sentBodies.getFirst()).path("eventId").asString()).isEqualTo(eventId.toString());
        assertThat(database.outboxDelivery(outboxId).sentAt()).isPresent();
        assertThat(bus.receiveAll(MessageBus.STOREFRONT_QUEUE))
                .singleElement()
                .satisfies(delivered -> assertThat(eventId(delivered)).isEqualTo(eventId));
    }

    @Test
    void publishNextBatch_shouldLogPublishedWithEventId_whenRowSent(CapturedOutput output) {
        var eventId = UUID.randomUUID();
        database.insertOutbox(PRODUCT_CHANGED, envelope(eventId), OutboxState.UNSENT);

        publisher.publishNextBatch();

        assertThat(output.getAll().lines())
                .anySatisfy(line -> assertThat(line)
                        .contains("OUTBOX_MESSAGE_PUBLISHED")
                        .contains(eventId.toString()));
    }

    private OutboxPublisher publisherUsing(SnsClient sns, Clock publisherClock) {
        return new OutboxPublisher(outboxRepository, sns, eventIdReader, topic, properties, publisherClock);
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
