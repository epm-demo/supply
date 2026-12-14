package com.platform.supply.config.messaging;

import io.awspring.cloud.autoconfigure.sns.SnsClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AwsClientTimeoutConfig {

    @Bean
    public SnsClientCustomizer snsClientTimeouts(AwsTimeoutProperties properties) {
        return new AwsClientTimeouts(properties)::applyTo;
    }
}
