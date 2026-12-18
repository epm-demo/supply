package com.platform.supply.api.bulkhead;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.platform.supply.service.product.ProductService;
import com.platform.supply.support.DatabaseFixture.OrderRow;
import com.platform.supply.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@TestPropertySource(properties = {
        "supply.bulkhead.permits=" + SharedBulkheadIT.PERMITS,
        "supply.bulkhead.max-wait=200ms"
})
class SharedBulkheadIT extends IntegrationTest {

    static final int PERMITS = 2;

    private static final long HOLD_TIMEOUT_SECONDS = 10;
    private static final String UNKNOWN_FAMILY_PATH = "/warehouses";
    private static final Duration READINESS_TIMEOUT = Duration.ofSeconds(10);

    @MockitoSpyBean
    private ProductService productService;

    private final ExecutorService callers = Executors.newVirtualThreadPerTaskExecutor();
    private final CountDownLatch holdersInside = new CountDownLatch(PERMITS);
    private final CountDownLatch releaseHolders = new CountDownLatch(1);

    private UUID productId;

    @BeforeEach
    void seedProduct() {
        productId = database.insertProduct("SKU-BULKHEAD");
    }

    @AfterEach
    void releaseAndAwaitCallers() {
        releaseHolders.countDown();
        callers.close();
    }

    @Test
    void getProduct_shouldReturn503ProblemWithRetryAfter_whenAllPermitsHeld() throws InterruptedException {
        holdAllPermits();

        var result = get("/products/{id}", productId);

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result).headers().hasValue(HttpHeaders.RETRY_AFTER, "5");
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(body(result).path("status").asInt()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
        assertThat(body(result).path("detail").asString())
                .isEqualTo("Too many calls are in progress; retry later");
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /products",
            "POST, /products",
            "PATCH, /products/{id}",
            "POST, /products/{id}/units",
            "PUT, /products/{id}/units/{id}",
            "DELETE, /products/{id}/units/{id}",
            "PUT, /products/{id}/prices/{id}",
            "GET, /price-types",
            "POST, /price-types",
            "GET, /categories",
            "POST, /categories",
            "GET, /clients",
            "POST, /clients",
            "GET, /clients/{id}"
    })
    void nonOrderEndpoint_shouldReturn503WithRetryAfter_whenAllPermitsHeld(String method, String path)
            throws InterruptedException {
        holdAllPermits();

        var result = call(method, path.replace("{id}", productId.toString()));

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result).headers().hasValue(HttpHeaders.RETRY_AFTER, "5");
    }

    @Test
    void unknownEndpoint_shouldReturn503_whenAllPermitsHeld() throws InterruptedException {
        holdAllPermits();

        var result = get(UNKNOWN_FAMILY_PATH);

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void unknownEndpoint_shouldReturn404_whenPermitsFree() {
        var result = get(UNKNOWN_FAMILY_PATH);

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void listOrders_shouldReturn503WithRetryAfter_whenAllPermitsHeld() throws InterruptedException {
        holdAllPermits();

        var result = get("/orders");

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result).headers().hasValue(HttpHeaders.RETRY_AFTER, "5");
    }

    @Test
    void getOrder_shouldReturn503WithRetryAfter_whenAllPermitsHeld() throws InterruptedException {
        var orderId = insertPendingOrder();
        holdAllPermits();

        var result = get("/orders/{id}", orderId);

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result).headers().hasValue(HttpHeaders.RETRY_AFTER, "5");
    }

    @Test
    void getOrder_shouldReturn200_whenPermitsFree() {
        var orderId = insertPendingOrder();

        var result = get("/orders/{id}", orderId);

        assertThat(result).hasStatus(HttpStatus.OK);
    }

    @Test
    void patchOrder_shouldReturn200_whenAllPermitsHeld() throws InterruptedException {
        var orderId = insertPendingOrder();
        holdAllPermits();

        var result = patch(Map.of("status", "ACCEPTED"), "/orders/{id}", orderId);

        assertThat(result).hasStatus(HttpStatus.OK);
    }

    @Test
    void healthCheckPath_shouldReturn401_whenUnauthenticatedAndAllPermitsHeld() throws InterruptedException {
        holdAllPermits();

        var result = mvc.get().uri("/categories").exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void readiness_shouldBypassBulkhead_whenAllPermitsHeld() throws InterruptedException {
        holdAllPermits();

        await().atMost(READINESS_TIMEOUT)
                .untilAsserted(() -> assertThat(mvc.get().uri("/actuator/health/readiness").exchange())
                        .hasStatus(HttpStatus.OK));
    }

    @Test
    void getProduct_shouldStillReturn503_whenEarlierCallsWereRejected() throws InterruptedException {
        holdAllPermits();
        IntStream.range(0, PERMITS)
                .forEach(call -> assertThat(get("/categories")).hasStatus(HttpStatus.SERVICE_UNAVAILABLE));

        var result = get("/products/{id}", productId);

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void getProduct_shouldReturn200_whenHeldCallsSucceeded() throws InterruptedException {
        var holders = holdAllPermits();
        releaseHolders.countDown();
        assertThat(holders).allSatisfy(holder -> assertThat(holder.join()).hasStatus(HttpStatus.OK));

        var result = get("/products/{id}", productId);

        assertThat(result).hasStatus(HttpStatus.OK);
    }

    @Test
    void getProduct_shouldReturn200_whenMorePriorCallsFailedThanPermits() {
        IntStream.rangeClosed(0, PERMITS)
                .forEach(call -> assertThat(get("/products/{id}", UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND));

        var result = get("/products/{id}", productId);

        assertThat(result).hasStatus(HttpStatus.OK);
    }

    private MvcTestResult call(String method, String path) {
        return switch (method) {
            case "GET" -> get(path);
            case "DELETE" -> delete(path);
            case "POST" -> post(Map.of(), path);
            case "PUT" -> put(Map.of(), path);
            case "PATCH" -> patch(Map.of(), path);
            default -> throw new IllegalArgumentException("Unsupported method " + method);
        };
    }

    private UUID insertPendingOrder() {
        var clientId = database.insertClient("CL-BULKHEAD", database.insertPriceType("PT-BULKHEAD"));
        return database.insertOrder(new OrderRow("SF-BULKHEAD", clientId, productId, "PENDING", Instant.now()));
    }

    private List<CompletableFuture<MvcTestResult>> holdAllPermits() throws InterruptedException {
        doAnswer(invocation -> {
            holdersInside.countDown();
            releaseHolders.await(HOLD_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return invocation.callRealMethod();
        }).when(productService).getProduct(any());
        var holders = IntStream.range(0, PERMITS)
                .mapToObj(call -> CompletableFuture.supplyAsync(() -> get("/products/{id}", productId), callers))
                .toList();
        assertThat(holdersInside.await(HOLD_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        return holders;
    }
}
