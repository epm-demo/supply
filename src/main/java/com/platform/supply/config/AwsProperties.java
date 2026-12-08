package com.platform.supply.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("supply.aws")
public record AwsProperties(
        String endpoint,
        @NotBlank String region,
        String accessKey,
        String secretKey,
        String topicArn,
        @NotBlank String topicName,
        @NotBlank String queueName) {
}
