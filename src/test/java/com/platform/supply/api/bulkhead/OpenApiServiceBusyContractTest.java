package com.platform.supply.api.bulkhead;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

class OpenApiServiceBusyContractTest {

    private static final String SERVICE_BUSY_REF = "#/components/responses/ServiceBusy";
    private static final Set<String> HTTP_METHODS = Set.of("get", "put", "post", "delete", "patch", "head",
            "options", "trace");

    private static Map<String, Object> spec;

    @BeforeAll
    static void loadSpec() throws IOException {
        try (InputStream source = OpenApiServiceBusyContractTest.class.getResourceAsStream("/openapi.yaml")) {
            spec = new Yaml().load(source);
        }
    }

    @Test
    void spec_shouldDeclareServiceBusy503_onEveryNonOrderOperation() {
        var nonOrderOperations = operations(false);

        assertThat(nonOrderOperations).isNotEmpty()
                .allSatisfy(operation -> assertThat(operation.serviceBusyRef())
                        .as("503 of %s", operation.name())
                        .isEqualTo(SERVICE_BUSY_REF));
    }

    @Test
    void spec_shouldDeclareServiceBusy503_onEveryUnitOperation() {
        var unitOperations = operations(false).stream()
                .filter(operation -> operation.path().contains("/units"))
                .toList();

        assertThat(unitOperations).extracting(Operation::name)
                .containsExactlyInAnyOrder("POST /products/{id}/units", "PUT /products/{id}/units/{unitId}",
                        "DELETE /products/{id}/units/{unitId}");
        assertThat(unitOperations).allSatisfy(operation -> assertThat(operation.serviceBusyRef())
                .isEqualTo(SERVICE_BUSY_REF));
    }

    @Test
    void spec_shouldDeclareServiceBusy503_onEveryOrderRead() {
        var orderReads = operations(true).stream()
                .filter(operation -> operation.name().startsWith("GET "))
                .toList();

        assertThat(orderReads).extracting(Operation::name)
                .containsExactlyInAnyOrder("GET /orders", "GET /orders/{id}");
        assertThat(orderReads).allSatisfy(operation -> assertThat(operation.serviceBusyRef())
                .as("503 of %s", operation.name())
                .isEqualTo(SERVICE_BUSY_REF));
    }

    @Test
    void spec_shouldNotDeclare503_onOrderWrites() {
        var orderWrites = operations(true).stream()
                .filter(operation -> !operation.name().startsWith("GET "))
                .toList();

        assertThat(orderWrites).isNotEmpty()
                .allSatisfy(operation -> assertThat(operation.serviceBusyRef())
                        .as("503 of %s", operation.name())
                        .isNull());
    }

    @Test
    void serviceBusyResponse_shouldDeclareRetryAfterHeader() {
        var serviceBusy = child(child(child(spec, "components"), "responses"), "ServiceBusy");

        assertThat(child(serviceBusy, "headers")).containsKey("Retry-After");
    }

    private static List<Operation> operations(boolean orderPaths) {
        return child(spec, "paths").entrySet()
                .stream()
                .filter(path -> isOrderPath(path.getKey()) == orderPaths)
                .flatMap(path -> child(spec, "paths", path.getKey()).entrySet()
                        .stream()
                        .filter(entry -> HTTP_METHODS.contains(entry.getKey()))
                        .map(entry -> Operation.of(path.getKey(), entry.getKey(), asMap(entry.getValue()))))
                .toList();
    }

    private static boolean isOrderPath(String path) {
        return path.equals("/orders") || path.startsWith("/orders/");
    }

    private static Map<String, Object> child(Map<String, Object> node, String... keys) {
        var current = node;
        for (var key : keys) {
            current = asMap(current.get(key));
        }
        return current;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object node) {
        return node == null ? Map.of() : (Map<String, Object>) node;
    }

    private record Operation(String path, String name, Object serviceBusyRef) {

        static Operation of(String path, String method, Map<String, Object> operation) {
            var serviceBusy = child(operation, "responses", "503");
            return new Operation(path, method.toUpperCase() + " " + path, serviceBusy.get("$ref"));
        }
    }
}
