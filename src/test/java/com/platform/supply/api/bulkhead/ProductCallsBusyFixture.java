package com.platform.supply.api.bulkhead;

import java.time.Duration;

public final class ProductCallsBusyFixture {

    private ProductCallsBusyFixture() {}

    public static ProductCallsBusyException overLimitAfter(Duration maxWait) {
        return new ProductCallsBusyException(maxWait);
    }
}
