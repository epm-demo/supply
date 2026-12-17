package com.platform.supply.logging;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("supply.logging")
record SlowRequestLogProperties(@NotNull Duration slowRequestThreshold) {}
