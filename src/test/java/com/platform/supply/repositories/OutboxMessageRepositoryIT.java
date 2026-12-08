package com.platform.supply.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.entities.outbox.OutboxMessage;
import com.platform.supply.repositories.OutboxMessageRepository;
import com.platform.supply.support.DatabaseFixture.OutboxState;
import com.platform.supply.support.IntegrationTest;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class OutboxMessageRepositoryIT extends IntegrationTest {

    private static final String EVENT_TYPE = "ClientChanged";
    private static final long LATCH_TIMEOUT_SECONDS = 10;
    private static final String ENVELOPE = "{\"eventType\":\"ClientChanged\",\"version\":1,\"payload\":{}}";

    @Autowired
    private OutboxMessageRepository repository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;

    @BeforeEach
    void createTransactionTemplate() {
        transaction = new TransactionTemplate(transactionManager);
    }

    @Test
    void lockUnsentBatch_shouldReturnOnlyUnsentRows_whenSentAndFailedRowsExist() {
        var unsentId = database.insertOutbox(EVENT_TYPE, ENVELOPE, OutboxState.UNSENT);
        database.insertOutbox(EVENT_TYPE, ENVELOPE, OutboxState.SENT);
        database.insertOutbox(EVENT_TYPE, ENVELOPE, OutboxState.FAILED);

        var batch = lockBatchIds(10);

        assertThat(batch).containsExactly(unsentId);
    }

    @Test
    void lockUnsentBatch_shouldReturnOldestRowsUpToBatchSize_whenMoreRowsUnsent() {
        var ids = IntStream.range(0, 5)
                .mapToObj(index -> database.insertOutbox(EVENT_TYPE, ENVELOPE, OutboxState.UNSENT))
                .toList();

        var batch = lockBatchIds(3);

        assertThat(batch).containsExactlyElementsOf(ids.subList(0, 3));
    }

    @Test
    void lockUnsentBatch_shouldSkipRowsLockedByAnotherTransaction_whenCalledConcurrently() throws Exception {
        var ids = IntStream.range(0, 4)
                .mapToObj(index -> database.insertOutbox(EVENT_TYPE, ENVELOPE, OutboxState.UNSENT))
                .toList();
        var firstBatchLocked = new CountDownLatch(1);
        var secondBatchRead = new CountDownLatch(1);
        var firstBatch = CompletableFuture.supplyAsync(() -> transaction.execute(status -> {
            var locked = idsOf(repository.lockUnsentBatch(2));
            firstBatchLocked.countDown();
            awaitLatch(secondBatchRead);
            return locked;
        }));
        awaitLatch(firstBatchLocked);

        var secondBatch = lockBatchIds(10);
        secondBatchRead.countDown();

        assertThat(firstBatch.get()).containsExactlyElementsOf(ids.subList(0, 2));
        assertThat(secondBatch).containsExactlyElementsOf(ids.subList(2, 4));
    }

    private List<UUID> lockBatchIds(int batchSize) {
        return transaction.execute(status -> idsOf(repository.lockUnsentBatch(batchSize)));
    }

    private static List<UUID> idsOf(List<OutboxMessage> messages) {
        return messages.stream()
                .map(OutboxMessage::getId)
                .toList();
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            if (!latch.await(LATCH_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("The other transaction did not reach the expected step");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the other transaction", e);
        }
    }
}
