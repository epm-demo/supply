package com.platform.supply.config.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.event.outbox.PublishResendLogger;
import com.platform.supply.support.IntegrationTest;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import software.amazon.awssdk.services.sns.SnsClient;

class SnsClientConfigurationIT extends IntegrationTest {

    @Autowired
    private SnsClient snsClient;

    @Autowired
    private AwsTimeoutProperties timeoutProperties;

    @Test
    void snsClient_shouldHaveExactlyOneResendLogger_whenBuiltBySpring() {
        var interceptors = snsClient.serviceClientConfiguration().overrideConfiguration().executionInterceptors();

        assertThat(interceptors)
                .filteredOn(PublishResendLogger.class::isInstance)
                .hasSize(1);
    }

    @Test
    void snsClient_shouldKeepConfiguredAttemptTimeout_whenResendLoggerIsRegistered() {
        var configuration = snsClient.serviceClientConfiguration().overrideConfiguration();

        assertThat(configuration.apiCallAttemptTimeout()).contains(timeoutProperties.apiCallAttemptTimeout());
        assertThat(timeoutProperties.apiCallAttemptTimeout()).isEqualTo(Duration.ofSeconds(5));
    }

    @Test
    void snsClient_shouldKeepConfiguredCallTimeout_whenResendLoggerIsRegistered() {
        var configuration = snsClient.serviceClientConfiguration().overrideConfiguration();

        assertThat(configuration.apiCallTimeout()).contains(timeoutProperties.apiCallTimeout());
        assertThat(timeoutProperties.apiCallTimeout()).isEqualTo(Duration.ofSeconds(10));
    }
}
