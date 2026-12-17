package com.platform.supply.logging;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

@Slf4j
class SlowRequestLogger implements HandlerInterceptor {

    private static final String START_ATTRIBUTE = SlowRequestLogger.class.getName() + ".start";

    private final Duration threshold;

    SlowRequestLogger(Duration threshold) {
        this.threshold = threshold;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        request.setAttribute(START_ATTRIBUTE, System.nanoTime());
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
            @Nullable Exception failure) {
        if (request.getAttribute(START_ATTRIBUTE) instanceof Long start) {
            var elapsed = Duration.ofNanos(System.nanoTime() - start);
            if (elapsed.compareTo(threshold) >= 0) {
                logSlowRequest(request, response, elapsed);
            }
        }
    }

    private void logSlowRequest(HttpServletRequest request, HttpServletResponse response, Duration elapsed) {
        log.atInfo()
                .addKeyValue("event", LogEvent.SLOW_REQUEST)
                .addKeyValue("method", request.getMethod())
                .addKeyValue("route", route(request))
                .addKeyValue("status", response.getStatus())
                .addKeyValue("durationMs", elapsed.toMillis())
                .log("Request took longer than the slow request threshold");
    }

    private static String route(HttpServletRequest request) {
        return Optional.ofNullable(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE))
                .map(Object::toString)
                .orElseGet(request::getRequestURI);
    }
}
