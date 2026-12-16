package com.platform.supply.api.bulkhead;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("supply.bulkhead.products")
record ProductBulkheadProperties(@Positive int permits, @NotNull Duration maxWait) {}
