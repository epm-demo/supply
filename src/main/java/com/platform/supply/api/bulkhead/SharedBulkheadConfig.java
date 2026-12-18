package com.platform.supply.api.bulkhead;

import io.micrometer.observation.ObservationRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
class SharedBulkheadConfig implements WebMvcConfigurer {

    private static final String[] ORDER_PATHS = {"/orders", "/orders/**"};
    private static final String[] UNLIMITED_PATHS = {"/error", "/actuator/**"};

    private final SharedBulkheadProperties properties;
    private final ObjectProvider<ObservationRegistry> observationRegistry;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        var bulkhead = new SharedBulkhead(properties.permits(), properties.maxWait(),
                observationRegistry.getIfAvailable(() -> ObservationRegistry.NOOP));
        registry.addInterceptor(bulkhead)
                .addPathPatterns("/**")
                .excludePathPatterns(ORDER_PATHS)
                .excludePathPatterns(UNLIMITED_PATHS);
        registry.addInterceptor(new ReadRequestsOnly(bulkhead))
                .addPathPatterns(ORDER_PATHS);
    }
}
