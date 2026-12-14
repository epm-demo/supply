package com.platform.supply.config.messaging;

import lombok.RequiredArgsConstructor;
import software.amazon.awssdk.awscore.client.builder.AwsClientBuilder;
import software.amazon.awssdk.awscore.client.builder.AwsSyncClientBuilder;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;

@RequiredArgsConstructor
public class AwsClientTimeouts {

    private final AwsTimeoutProperties properties;

    public <B extends AwsClientBuilder<B, ?> & AwsSyncClientBuilder<B, ?>> B applyTo(B builder) {
        var limits = builder.overrideConfiguration()
                .toBuilder()
                .apiCallAttemptTimeout(properties.apiCallAttemptTimeout())
                .apiCallTimeout(properties.apiCallTimeout())
                .build();
        return builder.overrideConfiguration(limits)
                .httpClientBuilder(Apache5HttpClient.builder()
                        .connectionTimeout(properties.connectionTimeout())
                        .socketTimeout(properties.socketTimeout()));
    }
}
