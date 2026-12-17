package com.platform.supply.api.bulkhead;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.platform.supply.fixture.RecordingObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.handler.MappedInterceptor;
import org.springframework.web.util.ServletRequestPathUtils;

class SharedBulkheadConfigTest {

    private static final Object HANDLER = new Object();

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(BulkheadPropertiesConfiguration.class, SharedBulkheadConfig.class);

    private final ApplicationContextRunner applicationYamlRunner = contextRunner
            .withInitializer(new ConfigDataApplicationContextInitializer());

    @Test
    void properties_shouldDefaultToEightPermits_whenPermitsEnvUnset() {
        applicationYamlRunner.run(context -> assertThat(context.getBean(SharedBulkheadProperties.class).permits())
                .isEqualTo(8));
    }

    @Test
    void properties_shouldDefaultToTenSecondMaxWait_whenMaxWaitEnvUnset() {
        applicationYamlRunner.run(context -> assertThat(context.getBean(SharedBulkheadProperties.class).maxWait())
                .isEqualTo(Duration.ofSeconds(10)));
    }

    @Test
    void properties_shouldUsePermitsFromEnvironment_whenPermitsEnvSet() {
        applicationYamlRunner.withInitializer(context -> context.getEnvironment()
                .getPropertySources()
                .addFirst(environment(Map.of("SUPPLY_BULKHEAD_PERMITS", "3"))))
                .run(context -> assertThat(context.getBean(SharedBulkheadProperties.class).permits())
                        .isEqualTo(3));
    }

    @Test
    void addInterceptors_shouldAdmitEightCallsThenReject_whenDefaultPermitsApply() {
        applicationYamlRunner.withInitializer(context -> context.getEnvironment()
                .getPropertySources()
                .addFirst(environment(Map.of("SUPPLY_BULKHEAD_MAX_WAIT", "0ms"))))
                .run(context -> {
                    var bulkhead = registeredInterceptor(context.getBean(WebMvcConfigurer.class));
                    IntStream.range(0, 8)
                            .forEach(call -> bulkhead.preHandle(request("GET", "/products"),
                                    new MockHttpServletResponse(), HANDLER));

                    assertThatThrownBy(() -> bulkhead.preHandle(request("GET", "/products"),
                            new MockHttpServletResponse(), HANDLER))
                            .isInstanceOf(BulkheadFullException.class);
                });
    }

    @Test
    void addInterceptors_shouldAdmitConfiguredPermitCount_whenPermitsSet() {
        contextRunner.withPropertyValues("supply.bulkhead.permits=2",
                "supply.bulkhead.max-wait=0ms")
                .run(context -> {
                    var bulkhead = registeredInterceptor(context.getBean(WebMvcConfigurer.class));

                    bulkhead.preHandle(request("GET", "/products"), new MockHttpServletResponse(), HANDLER);
                    bulkhead.preHandle(request("GET", "/clients"), new MockHttpServletResponse(), HANDLER);

                    assertThatThrownBy(() -> bulkhead.preHandle(request("GET", "/categories"),
                            new MockHttpServletResponse(), HANDLER))
                            .isInstanceOf(BulkheadFullException.class);
                });
    }

    @Test
    void addInterceptors_shouldRejectAfterConfiguredMaxWait_whenMaxWaitSet() {
        contextRunner.withPropertyValues("supply.bulkhead.permits=1",
                "supply.bulkhead.max-wait=250ms")
                .run(context -> {
                    var bulkhead = registeredInterceptor(context.getBean(WebMvcConfigurer.class));
                    bulkhead.preHandle(request("GET", "/products"), new MockHttpServletResponse(), HANDLER);

                    assertThatThrownBy(() -> bulkhead.preHandle(request("GET", "/products"),
                            new MockHttpServletResponse(), HANDLER))
                            .isInstanceOf(BulkheadFullException.class)
                            .hasMessage("No bulkhead slot became free within 250 ms");
                });
    }

    @Test
    void addInterceptors_shouldRecordWaitOnApplicationObservationRegistry_whenRegistryBeanPresent() {
        var registry = ObservationRegistry.create();
        var observations = RecordingObservationHandler.registeredOn(registry);
        contextRunner.withBean(ObservationRegistry.class, () -> registry)
                .withPropertyValues("supply.bulkhead.permits=1", "supply.bulkhead.max-wait=0ms")
                .run(context -> {
                    var bulkhead = registeredInterceptor(context.getBean(WebMvcConfigurer.class));

                    bulkhead.preHandle(request("GET", "/products"), new MockHttpServletResponse(), HANDLER);

                    assertThat(observations.stopped("supply.bulkhead.wait")).hasSize(1);
                });
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /products",
            "POST, /products",
            "GET, /products/1",
            "PATCH, /products/1",
            "POST, /products/1/units",
            "PUT, /products/1/units/2",
            "DELETE, /products/1/units/2",
            "PUT, /products/1/prices/2",
            "GET, /price-types",
            "POST, /price-types",
            "GET, /categories",
            "POST, /categories",
            "GET, /clients",
            "POST, /clients",
            "GET, /clients/1",
            "GET, /",
            "GET, /reports",
            "POST, /suppliers/1/contracts",
            "GET, /orders-archive",
            "GET, /ordersheet"
    })
    void addInterceptors_shouldLimitPath_whenPathIsNotOrderErrorOrActuator(String method, String path) {
        contextRunner.withPropertyValues("supply.bulkhead.permits=1",
                "supply.bulkhead.max-wait=0ms")
                .run(context -> assertThat(registeredMapping(context.getBean(WebMvcConfigurer.class))
                        .matches(parsedRequest(method, path))).isTrue());
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /orders",
            "GET, /orders/1",
            "PATCH, /orders/1",
            "GET, /error",
            "GET, /actuator",
            "GET, /actuator/health",
            "GET, /actuator/health/liveness",
            "GET, /actuator/health/readiness"
    })
    void addInterceptors_shouldNotLimitPath_whenPathIsOrderErrorOrActuator(String method, String path) {
        contextRunner.withPropertyValues("supply.bulkhead.permits=1",
                "supply.bulkhead.max-wait=0ms")
                .run(context -> assertThat(registeredMapping(context.getBean(WebMvcConfigurer.class))
                        .matches(parsedRequest(method, path))).isFalse());
    }

    @Test
    void properties_shouldFailStartup_whenPermitsNotPositive() {
        contextRunner.withPropertyValues("supply.bulkhead.permits=0",
                "supply.bulkhead.max-wait=1s")
                .run(context -> assertThat(context).hasFailed());
    }

    private static SystemEnvironmentPropertySource environment(Map<String, Object> variables) {
        return new SystemEnvironmentPropertySource("testEnvironment", variables);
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

    private static SharedBulkhead registeredInterceptor(WebMvcConfigurer configurer) {
        return (SharedBulkhead) registeredMapping(configurer).getInterceptor();
    }

    private static MockHttpServletRequest parsedRequest(String method, String path) {
        var request = request(method, path);
        ServletRequestPathUtils.parseAndCache(request);
        return request;
    }

    private static MockHttpServletRequest request(String method, String path) {
        return new MockHttpServletRequest(method, path);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(SharedBulkheadProperties.class)
    static class BulkheadPropertiesConfiguration {}

    private static final class ExposedInterceptorRegistry extends InterceptorRegistry {

        List<Object> interceptors() {
            return getInterceptors();
        }
    }
}
