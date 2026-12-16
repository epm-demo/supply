package com.platform.supply.api.bulkhead;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ProductCallBulkheadTest {

    private static final Duration NO_WAIT = Duration.ZERO;
    private static final Duration SHORT_WAIT = Duration.ofMillis(100);
    private static final Object HANDLER = new Object();

    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/products");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @AfterEach
    void clearInterruptFlag() {
        Thread.interrupted();
    }

    @Test
    void preHandle_shouldAdmitCall_whenPermitFree() {
        var bulkhead = new ProductCallBulkhead(1, NO_WAIT);

        var admitted = bulkhead.preHandle(request, response, HANDLER);

        assertThat(admitted).isTrue();
    }

    @Test
    void preHandle_shouldAdmitCallsUpToPermitCount_whenNoneReleased() {
        var bulkhead = new ProductCallBulkhead(3, NO_WAIT);

        var admitted = IntStream.range(0, 3)
                .mapToObj(call -> bulkhead.preHandle(request, response, HANDLER))
                .toList();

        assertThat(admitted).containsOnly(true);
    }

    @Test
    void preHandle_shouldRejectWithProductCallsBusy_whenAllPermitsHeld() {
        var bulkhead = saturated(2, NO_WAIT);

        assertThatThrownBy(() -> bulkhead.preHandle(request, response, HANDLER))
                .isInstanceOf(ProductCallsBusyException.class)
                .hasMessage("No product call slot became free within 0 ms");
    }

    @Test
    void preHandle_shouldWaitAtLeastMaxWaitBeforeRejecting_whenAllPermitsHeld() {
        var bulkhead = saturated(1, SHORT_WAIT);
        var startedAt = System.nanoTime();

        assertThatThrownBy(() -> bulkhead.preHandle(request, response, HANDLER))
                .isInstanceOf(ProductCallsBusyException.class)
                .hasMessage("No product call slot became free within 100 ms");
        assertThat(Duration.ofNanos(System.nanoTime() - startedAt)).isGreaterThanOrEqualTo(SHORT_WAIT);
    }

    @Test
    void preHandle_shouldRejectAndKeepInterruptFlag_whenInterruptedWhileWaiting() {
        var bulkhead = saturated(1, Duration.ofSeconds(10));
        Thread.currentThread().interrupt();

        assertThatThrownBy(() -> bulkhead.preHandle(request, response, HANDLER))
                .isInstanceOf(ProductCallsBusyException.class);
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
    }

    @Test
    void afterCompletion_shouldFreePermitForNextCall_whenCallSucceeded() {
        var bulkhead = saturated(1, NO_WAIT);

        bulkhead.afterCompletion(request, response, HANDLER, null);

        assertThat(bulkhead.preHandle(request, response, HANDLER)).isTrue();
    }

    @Test
    void afterCompletion_shouldFreePermitForNextCall_whenCallThrew() {
        var bulkhead = saturated(1, NO_WAIT);

        bulkhead.afterCompletion(request, response, HANDLER, new IllegalStateException("handler failed"));

        assertThat(bulkhead.preHandle(request, response, HANDLER)).isTrue();
    }

    @Test
    void afterCompletion_shouldFreeOnlyOnePermit_whenOneCallCompleted() {
        var bulkhead = saturated(2, NO_WAIT);

        bulkhead.afterCompletion(request, response, HANDLER, null);
        bulkhead.preHandle(request, response, HANDLER);

        assertThatThrownBy(() -> bulkhead.preHandle(request, response, HANDLER))
                .isInstanceOf(ProductCallsBusyException.class);
    }

    private ProductCallBulkhead saturated(int permits, Duration maxWait) {
        var bulkhead = new ProductCallBulkhead(permits, maxWait);
        for (var call = 0; call < permits; call++) {
            bulkhead.preHandle(request, response, HANDLER);
        }
        return bulkhead;
    }
}
