package com.platform.supply.api.bulkhead;

import java.time.Duration;

public class BulkheadFullException extends RuntimeException {

    BulkheadFullException(Duration maxWait) {
        super("No bulkhead slot became free within " + maxWait.toMillis() + " ms");
    }
}
