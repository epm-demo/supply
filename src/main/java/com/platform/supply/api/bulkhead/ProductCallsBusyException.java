package com.platform.supply.api.bulkhead;

import java.time.Duration;

public class ProductCallsBusyException extends RuntimeException {

    ProductCallsBusyException(Duration maxWait) {
        super("No product call slot became free within " + maxWait.toMillis() + " ms");
    }
}
