package com.platform.supply.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.entities.outbox.OutboxMessage;
import com.platform.supply.support.DatabaseFixture.OutboxState;
import com.platform.supply.support.IntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class OutboxMessageRepositoryIT extends IntegrationTest {

    private static final String EVENT_TYPE = "ClientChanged";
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
    void lockDueBatch_shouldReturnOnlyUnsentRows_whenSentAndFailedRowsExist() {
        var unsentId = database.insertOutbox(EVENT_TYPE, ENVELOPE, OutboxState.UNSENT);
        database.insertOutbox(EVENT_TYPE, ENVELOPE, OutboxState.SENT);
        database.insertOutbox(EVENT_TYPE, ENVELOPE, OutboxState.FAILED);

        var batch = lockBatchIds(10);

        assertThat(batch).containsExactly(unsentId);
    }

    @Test
    void lockDueBatch_shouldReturnOldestRowsUpToBatchSize_whenMoreRowsUnsent() {
        var ids = IntStream.range(0, 5)
                .mapToObj(index -> database.insertOutbox(EVENT_TYPE, ENVELOPE, OutboxState.UNSENT))
                .toList();

        var batch = lockBatchIds(3);

        assertThat(batch).containsExactlyElementsOf(ids.subList(0, 3));
    }

    @Test
    void lockDueBatch_shouldSkipRetriedRowUntilNextAttemptIsDue_whenRetryScheduled() {
        var now = Instant.now();
        var dueId = database.insertOutboxDueAt(EVENT_TYPE, ENVELOPE, now.minusSeconds(1));
        database.insertOutboxDueAt(EVENT_TYPE, ENVELOPE, now.plusSeconds(60));

        var ids = transaction.execute(status -> idsOf(repository.lockDueBatch(now, 10)));

        assertThat(ids).containsExactly(dueId);
    }

    private List<UUID> lockBatchIds(int batchSize) {
        return transaction.execute(status -> idsOf(repository.lockDueBatch(Instant.now(), batchSize)));
    }

    private static List<UUID> idsOf(List<OutboxMessage> messages) {
        return messages.stream()
                .map(OutboxMessage::getId)
                .toList();
    }
}
