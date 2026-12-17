package com.platform.supply.api.bulkhead;

import java.time.Duration;

public final class BulkheadFullFixture {

    private BulkheadFullFixture() {}

    public static BulkheadFullException fullAfter(Duration maxWait) {
        return new BulkheadFullException(maxWait);
    }
}
