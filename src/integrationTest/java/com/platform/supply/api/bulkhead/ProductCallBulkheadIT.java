package com.platform.supply.api.bulkhead;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.platform.supply.service.product.ProductService;
import com.platform.supply.support.IntegrationTest;
import java.util.List;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@TestPropertySource(properties = {
        "supply.bulkhead.products.permits=" + ProductCallBulkheadIT.PERMITS,
        "supply.bulkhead.products.max-wait=200ms"
})
class ProductCallBulkheadIT extends IntegrationTest {

    static final int PERMITS = 2;

    private static final long HOLD_TIMEOUT_SECONDS = 10;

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
    void getProduct_shouldReturn503WithRetryAfter_whenAllProductPermitsHeld() throws InterruptedException {
        holdAllPermits();

        var result = get("/products/{id}", productId);

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result).headers().hasValue(HttpHeaders.RETRY_AFTER, "5");
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(body(result).path("status").asInt()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
        assertThat(body(result).path("detail").asString())
                .isEqualTo("Too many product calls are in progress; retry later");
    }

    @Test
    void listOrders_shouldReturn200_whenAllProductPermitsHeld() throws InterruptedException {
        holdAllPermits();

        var result = get("/orders");

        assertThat(result).hasStatus(HttpStatus.OK);
    }

    @Test
    void getProduct_shouldReturn200_whenHeldProductCallsCompleted() throws InterruptedException {
        var holders = holdAllPermits();
        releaseHolders.countDown();
        assertThat(holders).allSatisfy(holder -> assertThat(holder.join()).hasStatus(HttpStatus.OK));

        var result = get("/products/{id}", productId);

        assertThat(result).hasStatus(HttpStatus.OK);
    }

    @Test
    void getProduct_shouldReturn200_whenMorePriorProductCallsFailedThanPermits() {
        IntStream.rangeClosed(0, PERMITS)
                .forEach(call -> assertThat(get("/products/{id}", UUID.randomUUID())).hasStatus(HttpStatus.NOT_FOUND));

        var result = get("/products/{id}", productId);

        assertThat(result).hasStatus(HttpStatus.OK);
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
