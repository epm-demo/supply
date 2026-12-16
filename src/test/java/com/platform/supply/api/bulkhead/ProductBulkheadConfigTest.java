package com.platform.supply.api.bulkhead;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.handler.MappedInterceptor;

class ProductBulkheadConfigTest {

    private static final Object HANDLER = new Object();

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(BulkheadPropertiesConfiguration.class, ProductBulkheadConfig.class);

    @Test
    void addInterceptors_shouldAdmitConfiguredPermitCount_whenPermitsSet() {
        contextRunner.withPropertyValues("supply.bulkhead.products.permits=2",
                "supply.bulkhead.products.max-wait=0ms")
                .run(context -> {
                    var bulkhead = registeredInterceptor(context.getBean(WebMvcConfigurer.class));

                    bulkhead.preHandle(productRequest(), new MockHttpServletResponse(), HANDLER);
                    bulkhead.preHandle(productRequest(), new MockHttpServletResponse(), HANDLER);

                    assertThatThrownBy(
                            () -> bulkhead.preHandle(productRequest(), new MockHttpServletResponse(), HANDLER))
                            .isInstanceOf(ProductCallsBusyException.class);
                });
    }

    @Test
    void addInterceptors_shouldRejectAfterConfiguredMaxWait_whenMaxWaitSet() {
        contextRunner.withPropertyValues("supply.bulkhead.products.permits=1",
                "supply.bulkhead.products.max-wait=250ms")
                .run(context -> {
                    var bulkhead = registeredInterceptor(context.getBean(WebMvcConfigurer.class));
                    bulkhead.preHandle(productRequest(), new MockHttpServletResponse(), HANDLER);

                    assertThatThrownBy(
                            () -> bulkhead.preHandle(productRequest(), new MockHttpServletResponse(), HANDLER))
                            .isInstanceOf(ProductCallsBusyException.class)
                            .hasMessage("No product call slot became free within 250 ms");
                });
    }

    @Test
    void addInterceptors_shouldApplyToProductPathsOnly_whenRegistered() {
        contextRunner.withPropertyValues("supply.bulkhead.products.permits=1",
                "supply.bulkhead.products.max-wait=0ms")
                .run(context -> {
                    var mapped = registeredMapping(context.getBean(WebMvcConfigurer.class));

                    assertThat(mapped.matches(parsedRequest("GET", "/products"))).isTrue();
                    assertThat(mapped.matches(parsedRequest("PUT", "/products/1/prices/2"))).isTrue();
                    assertThat(mapped.matches(parsedRequest("GET", "/orders"))).isFalse();
                });
    }

    @Test
    void properties_shouldFailStartup_whenPermitsNotPositive() {
        contextRunner.withPropertyValues("supply.bulkhead.products.permits=0",
                "supply.bulkhead.products.max-wait=1s")
                .run(context -> assertThat(context).hasFailed());
    }

    private static MappedInterceptor registeredMapping(WebMvcConfigurer configurer) {
        var registry = new ExposedInterceptorRegistry();
        configurer.addInterceptors(registry);
        return registry.interceptors()
                .stream()
                .map(MappedInterceptor.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private static ProductCallBulkhead registeredInterceptor(WebMvcConfigurer configurer) {
        return (ProductCallBulkhead) registeredMapping(configurer).getInterceptor();
    }

    private static MockHttpServletRequest parsedRequest(String method, String path) {
        var request = new MockHttpServletRequest(method, path);
        ServletRequestPathUtils.parseAndCache(request);
        return request;
    }

    private static MockHttpServletRequest productRequest() {
        return new MockHttpServletRequest("GET", "/products");
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ProductBulkheadProperties.class)
    static class BulkheadPropertiesConfiguration {}

    private static final class ExposedInterceptorRegistry extends InterceptorRegistry {

        List<Object> interceptors() {
            return getInterceptors();
        }
    }
}
