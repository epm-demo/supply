package com.platform.supply.api.bulkhead;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.springframework.web.servlet.HandlerInterceptor;

class SharedBulkhead implements HandlerInterceptor {

    private static final String WAIT_OBSERVATION = "supply.bulkhead.wait";
    private static final String WAIT_SPAN_NAME = "bulkhead wait";
    private static final String ACQUIRED_KEY = "supply.bulkhead.acquired";

    private final Semaphore permits;
    private final Duration maxWait;
    private final ObservationRegistry observationRegistry;

    SharedBulkhead(int permitCount, Duration maxWait, ObservationRegistry observationRegistry) {
        this.permits = new Semaphore(permitCount, true);
        this.maxWait = maxWait;
        this.observationRegistry = observationRegistry;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!acquireObserved()) {
            throw new BulkheadFullException(maxWait);
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
            @Nullable Exception failure) {
        permits.release();
    }

    private boolean acquireObserved() {
        var observation = Observation.createNotStarted(WAIT_OBSERVATION, observationRegistry)
                .contextualName(WAIT_SPAN_NAME)
                .start();
        try {
            var acquired = acquireWithinMaxWait();
            observation.lowCardinalityKeyValue(ACQUIRED_KEY, String.valueOf(acquired));
            return acquired;
        } finally {
            observation.stop();
        }
    }

    private boolean acquireWithinMaxWait() {
        try {
            return permits.tryAcquire(maxWait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
