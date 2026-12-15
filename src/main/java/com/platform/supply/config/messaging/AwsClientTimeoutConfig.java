package com.platform.supply.config.messaging;

import com.platform.supply.event.outbox.PublishResendLogger;
import io.awspring.cloud.autoconfigure.sns.SnsClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AwsClientTimeoutConfig {

    @Bean
    public SnsClientCustomizer snsClientTimeouts(AwsTimeoutProperties properties) {
        return new AwsClientTimeouts(properties)::applyTo;
    }

    @Bean
    public SnsClientCustomizer snsResendLogging(PublishResendLogger publishResendLogger) {
        return builder -> {
            var configuration = builder.overrideConfiguration()
                    .toBuilder()
                    .addExecutionInterceptor(publishResendLogger)
                    .build();
            builder.overrideConfiguration(configuration);
        };
    }
}
