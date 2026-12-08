package com.platform.supply.event.orderplaced;

import com.platform.supply.logging.LogEvent;
import io.awspring.cloud.sqs.annotation.SqsListener;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConditionalOnBooleanProperty("supply.consumer.enabled")
@RequiredArgsConstructor
public class OrderPlacedQueueListener {

    private final OrderPlacedHandler handler;

    @SqsListener("${supply.aws.queue-name}")
    public void onMessage(String body) {
        try {
            handler.handle(body);
        } catch (UnprocessableEventException e) {
            logUnprocessable(e);
            throw e;
        } catch (RuntimeException e) {
            log.atError()
                    .addKeyValue("event", LogEvent.QUEUE_MESSAGE_FAILED)
                    .setCause(e)
                    .log("Message failed and is left for redelivery");
            throw e;
        }
    }

    private void logUnprocessable(UnprocessableEventException e) {
        var entry = log.atError()
                .addKeyValue("event", LogEvent.QUEUE_MESSAGE_UNPROCESSABLE)
                .addKeyValue("reason", e.getMessage());
        if (e.getCause() != null) {
            entry = entry.setCause(e.getCause());
        }
        entry.log("Message cannot be processed and is left for the dead-letter queue");
    }
}
