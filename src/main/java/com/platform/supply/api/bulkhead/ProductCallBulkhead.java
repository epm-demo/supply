package com.platform.supply.api.bulkhead;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.springframework.web.servlet.HandlerInterceptor;

class ProductCallBulkhead implements HandlerInterceptor {

    private final Semaphore permits;
    private final Duration maxWait;

    ProductCallBulkhead(int permitCount, Duration maxWait) {
        this.permits = new Semaphore(permitCount, true);
        this.maxWait = maxWait;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!acquireWithinMaxWait()) {
            throw new ProductCallsBusyException(maxWait);
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
            @Nullable Exception failure) {
        permits.release();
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
