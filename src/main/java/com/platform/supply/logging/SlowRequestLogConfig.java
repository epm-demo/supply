package com.platform.supply.logging;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
class SlowRequestLogConfig implements WebMvcConfigurer {

    private final SlowRequestLogProperties properties;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SlowRequestLogger(properties.slowRequestThreshold()))
                .addPathPatterns("/**")
                .excludePathPatterns("/actuator/**")
                .order(Ordered.HIGHEST_PRECEDENCE);
    }
}
