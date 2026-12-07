package com.platform.supply.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("supply.consumer")
public record ConsumerProperties(
        boolean enabled,
        @NotNull Duration pollInterval,
        @Min(1) @Max(10) int maxMessages,
        @NotNull Duration waitTime,
        @Min(1) int maxReceives) {
}
