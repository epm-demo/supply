package com.platform.supply.api.bulkhead;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.HandlerInterceptor;

final class ReadRequestsOnly implements HandlerInterceptor {

    private static final Set<String> READ_METHODS = Set.of(HttpMethod.GET.name(), HttpMethod.HEAD.name());

    private final HandlerInterceptor delegate;

    ReadRequestsOnly(HandlerInterceptor delegate) {
        this.delegate = delegate;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        return !isRead(request) || delegate.preHandle(request, response, handler);
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
            @Nullable Exception failure) throws Exception {
        if (isRead(request)) {
            delegate.afterCompletion(request, response, handler, failure);
        }
    }

    private static boolean isRead(HttpServletRequest request) {
        return READ_METHODS.contains(request.getMethod());
    }
}
