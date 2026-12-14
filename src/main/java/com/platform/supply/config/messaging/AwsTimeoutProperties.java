package com.platform.supply.config.messaging;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("supply.aws.client")
public record AwsTimeoutProperties(
        @NotNull Duration connectionTimeout,
        @NotNull Duration socketTimeout,
        @NotNull Duration apiCallAttemptTimeout,
        @NotNull Duration apiCallTimeout) {}
