package com.platform.supply.api.bulkhead;

import java.time.Duration;

public final class ProductCallsBusyFixture {

    private ProductCallsBusyFixture() {}

    public static BulkheadFullException overLimitAfter(Duration maxWait) {
        return new BulkheadFullException(maxWait);
    }
}
