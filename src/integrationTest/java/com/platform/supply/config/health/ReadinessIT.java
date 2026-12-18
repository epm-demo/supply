package com.platform.supply.config.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.platform.supply.support.IntegrationTest;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class ReadinessIT extends IntegrationTest {

    private static final String READINESS_PATH = "/actuator/health/readiness";
    private static final Duration POOL_FILL_TIMEOUT = Duration.ofSeconds(10);

    @Test
    void readiness_shouldReturn200WithoutToken_whenDatabaseUpAndPoolFilled() {
        var result = awaitReady();

        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("UP");
    }

    @Test
    void readiness_shouldHideComponentsAndDetails_whenCalledWithoutToken() {
        var body = body(awaitReady());

        assertThat(body.has("components")).isFalse();
        assertThat(body.has("details")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/actuator",
            "/actuator/health",
            "/actuator/health/liveness",
            "/actuator/health/db",
            "/actuator/health/readiness/db",
            "/actuator/info",
            "/actuator/env"
    })
    void otherActuatorPath_shouldReturn401_whenTokenMissing(String path) {
        var result = mvc.get().uri(path).exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/actuator",
            "/actuator/health",
            "/actuator/health/liveness",
            "/actuator/health/db",
            "/actuator/health/readiness/db",
            "/actuator/info",
            "/actuator/env"
    })
    void otherActuatorPath_shouldReturn403_whenTokenValid(String path) {
        var result = get(path);

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void readiness_shouldReturn401_whenMethodIsNotGet() {
        var result = mvc.post().uri(READINESS_PATH).exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private MvcTestResult awaitReady() {
        return await().atMost(POOL_FILL_TIMEOUT)
                .until(
                        () -> mvc.get().uri(READINESS_PATH).exchange(),
                        result -> result.getResponse().getStatus() == HttpStatus.OK.value());
    }
}
