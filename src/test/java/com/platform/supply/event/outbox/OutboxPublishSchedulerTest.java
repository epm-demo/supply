package com.platform.supply.event.outbox;

import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OutboxPublishSchedulerTest {

    @Mock
    private OutboxPublisher publisher;

    @InjectMocks
    private OutboxPublishScheduler scheduler;

    @Test
    void publishPendingEvents_shouldPublishNextBatch_whileBatchesAreFull() {
        when(publisher.publishNextBatch()).thenReturn(true, true, false);

        scheduler.publishPendingEvents();

        verify(publisher, times(3)).publishNextBatch();
    }

    @Test
    void publishPendingEvents_shouldPublishOneBatch_whenFirstBatchNotFull() {
        when(publisher.publishNextBatch()).thenReturn(false);

        scheduler.publishPendingEvents();

        verify(publisher, times(1)).publishNextBatch();
    }
}
