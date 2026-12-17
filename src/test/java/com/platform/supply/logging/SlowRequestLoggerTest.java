package com.platform.supply.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.platform.supply.fixture.LogCapture;
import java.time.Duration;
import java.util.Collections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

class SlowRequestLoggerTest {

    private static final Duration THRESHOLD = Duration.ofSeconds(1);
    private static final String SLOW_REQUEST = LogEvent.SLOW_REQUEST.name();
    private static final Object HANDLER = new Object();

    private final SlowRequestLogger logger = new SlowRequestLogger(THRESHOLD);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/products/42");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private LogCapture logs;

    @BeforeEach
    void captureLogs() {
        logs = LogCapture.of(SlowRequestLogger.class);
    }

    @AfterEach
    void releaseLogs() {
        logs.close();
    }

    @Test
    void preHandle_shouldLetRequestThrough_whenCalled() {
        var proceed = logger.preHandle(request, response, HANDLER);

        assertThat(proceed).isTrue();
    }

    @Test
    void afterCompletion_shouldLogOneSlowRequest_whenRequestTookExactlyThreshold() {
        startedAgo(THRESHOLD);

        logger.afterCompletion(request, response, HANDLER, null);

        assertThat(logs.eventsNamed(SLOW_REQUEST)).hasSize(1);
    }

    @Test
    void afterCompletion_shouldLogOneSlowRequest_whenRequestTookLongerThanThreshold() {
        startedAgo(Duration.ofSeconds(7));

        logger.afterCompletion(request, response, HANDLER, null);

        assertThat(logs.eventsNamed(SLOW_REQUEST)).hasSize(1);
    }

    @Test
    void afterCompletion_shouldLogNothing_whenRequestFasterThanThreshold() {
        logger.preHandle(request, response, HANDLER);

        logger.afterCompletion(request, response, HANDLER, null);

        assertThat(logs.events()).isEmpty();
    }

    @Test
    void afterCompletion_shouldLogNothing_whenPreHandleDidNotRecordStart() {
        logger.afterCompletion(request, response, HANDLER, null);

        assertThat(logs.events()).isEmpty();
    }

    @Test
    void afterCompletion_shouldLogSlowRequest_whenHandlerFailed() {
        startedAgo(THRESHOLD);

        logger.afterCompletion(request, response, HANDLER, new IllegalStateException("handler failed"));

        assertThat(logs.eventsNamed(SLOW_REQUEST)).hasSize(1);
    }

    @Test
    void afterCompletion_shouldLogAtInfo_whenRequestSlow() {
        startedAgo(THRESHOLD);

        logger.afterCompletion(request, response, HANDLER, null);

        assertThat(slowRequest().getLevel()).isEqualTo(Level.INFO);
    }

    @Test
    void afterCompletion_shouldLogMethodStatusAndDuration_whenRequestSlow() {
        response.setStatus(503);
        startedAgo(Duration.ofMillis(1500));

        logger.afterCompletion(request, response, HANDLER, null);

        var fields = LogCapture.fields(slowRequest());
        assertThat(fields).containsEntry("method", "GET").containsEntry("status", 503);
        assertThat((Long) fields.get("durationMs")).isGreaterThanOrEqualTo(1500L);
    }

    @Test
    void afterCompletion_shouldLogRoutePattern_whenHandlerMappingMatched() {
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/products/{id}");
        startedAgo(THRESHOLD);

        logger.afterCompletion(request, response, HANDLER, null);

        assertThat(LogCapture.fields(slowRequest())).containsEntry("route", "/products/{id}");
    }

    @Test
    void afterCompletion_shouldLogRequestUri_whenNoHandlerPatternMatched() {
        startedAgo(THRESHOLD);

        logger.afterCompletion(request, response, HANDLER, null);

        assertThat(LogCapture.fields(slowRequest())).containsEntry("route", "/products/42");
    }

    private void startedAgo(Duration elapsed) {
        logger.preHandle(request, response, HANDLER);
        var startAttribute = Collections.list(request.getAttributeNames())
                .stream()
                .filter(name -> request.getAttribute(name) instanceof Long)
                .findFirst()
                .orElseThrow();
        request.setAttribute(startAttribute, (Long) request.getAttribute(startAttribute) - elapsed.toNanos());
    }

    private ILoggingEvent slowRequest() {
        assertThat(logs.eventsNamed(SLOW_REQUEST)).hasSize(1);
        return logs.eventsNamed(SLOW_REQUEST).getFirst();
    }
}
