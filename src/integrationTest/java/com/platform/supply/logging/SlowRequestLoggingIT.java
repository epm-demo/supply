package com.platform.supply.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;

import com.platform.supply.service.product.ProductService;
import com.platform.supply.support.IntegrationTest;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@ExtendWith(OutputCaptureExtension.class)
class SlowRequestLoggingIT extends IntegrationTest {

    private static final Duration DEFAULT_THRESHOLD = Duration.ofSeconds(1);
    private static final String SLOW_TRACE_ID = "5af7183fb1d4cf5f6f2d6a3b1c9e8d70";
    private static final String FAST_TRACE_ID = "6bf8294fc2e5d06070e3e7b4c2af9e81";

    @MockitoSpyBean
    private ProductService productService;

    private UUID slowProductId;
    private UUID fastProductId;

    @BeforeEach
    void seedProducts() {
        slowProductId = database.insertProduct("SKU-SLOW");
        fastProductId = database.insertProduct("SKU-FAST");
        doAnswer(invocation -> {
            Thread.sleep(DEFAULT_THRESHOLD.toMillis());
            return invocation.callRealMethod();
        }).when(productService).getProduct(slowProductId);
    }

    @Test
    void getProduct_shouldWriteOneSlowRequestLineWithTraceId_whenRequestTakesThreshold(CapturedOutput output) {
        var result = getProductTraced(slowProductId, SLOW_TRACE_ID);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(slowRequestLines(output)).singleElement()
                .satisfies(line -> assertThat(line).contains("\"traceId\":\"" + SLOW_TRACE_ID + "\""));
    }

    @Test
    void getProduct_shouldLogRouteAndStatus_whenRequestSlow(CapturedOutput output) {
        getProductTraced(slowProductId, SLOW_TRACE_ID);

        assertThat(slowRequestLines(output)).singleElement()
                .satisfies(line -> assertThat(line).contains("\"route\":\"/products/{id}\"")
                        .contains("\"status\":200"));
    }

    @Test
    void getProduct_shouldWriteNoSlowRequestLine_whenRequestFasterThanThreshold(CapturedOutput output) {
        var result = getProductTraced(fastProductId, FAST_TRACE_ID);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(output.getAll()
                .lines()
                .filter(line -> line.contains(FAST_TRACE_ID))
                .filter(line -> line.contains(LogEvent.SLOW_REQUEST.name()))).isEmpty();
    }

    private MvcTestResult getProductTraced(UUID productId, String traceId) {
        return mvc.get()
                .uri("/products/{id}", productId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.validToken())
                .header("traceparent", "00-" + traceId + "-00f067aa0ba902b7-01")
                .exchange();
    }

    private static List<String> slowRequestLines(CapturedOutput output) {
        return output.getAll().lines().filter(line -> line.contains(LogEvent.SLOW_REQUEST.name())).toList();
    }
}
