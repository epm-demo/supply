package com.platform.supply.api.bulkhead;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
class ProductBulkheadConfig implements WebMvcConfigurer {

    private static final String[] PRODUCT_PATHS = {"/products", "/products/**"};

    private final ProductBulkheadProperties properties;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ProductCallBulkhead(properties.permits(), properties.maxWait()))
                .addPathPatterns(PRODUCT_PATHS);
    }
}
