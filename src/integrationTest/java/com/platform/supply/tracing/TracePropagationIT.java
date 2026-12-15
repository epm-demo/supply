package com.platform.supply.tracing;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.event.outbox.OutboxPublisher;
import com.platform.supply.support.IntegrationTest;
import com.platform.supply.support.MessageBus;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@ExtendWith(OutputCaptureExtension.class)
class TracePropagationIT extends IntegrationTest {

    private static final String REQUEST_TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String INCOMING_TRACEPARENT = "00-" + REQUEST_TRACE_ID + "-00f067aa0ba902b7-01";
    private static final Pattern TRACEPARENT_FORMAT = Pattern.compile("00-([0-9a-f]{32})-[0-9a-f]{16}-[0-9a-f]{2}");
    private static final Pattern LOGGED_TRACE_ID = Pattern.compile("\"traceId\":\"([0-9a-f]{32})\"");

    @Autowired
    private OutboxPublisher publisher;

    @Test
    void createProduct_shouldPublishRequestTraceId_whenTraceparentHeaderSent() {
        var result = createProduct("SKU-TRACE-1", INCOMING_TRACEPARENT);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(publishedTraceparent()).matches(TRACEPARENT_FORMAT).contains("-" + REQUEST_TRACE_ID + "-");
    }

    @Test
    void createProduct_shouldPublishNewTraceId_whenNoTraceparentHeader(CapturedOutput output) {
        var result = createProduct("SKU-TRACE-2", null);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        var publishedTraceId = traceIdOf(publishedTraceparent());
        assertThat(publishedTraceId).isNotEqualTo(REQUEST_TRACE_ID).isNotEqualTo("0".repeat(32));
        assertThat(output.getAll().lines().filter(line -> line.contains("PRODUCT_CREATED")))
                .singleElement()
                .satisfies(line -> assertThat(loggedTraceId(line)).isEqualTo(publishedTraceId));
    }

    private MvcTestResult createProduct(String externalId,
            String traceparent) {
        var request = mvc.post()
                .uri("/products")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.validToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(Map.of("externalId", externalId, "categoryId", categoryId,
                        "name", "Sunflower oil 1 L", "baseUnitName", "bottle")));
        if (traceparent != null) {
            request.header("traceparent", traceparent);
        }
        return request.exchange();
    }

    private String publishedTraceparent() {
        publisher.publishNextBatch();
        var messages = bus.receiveAll(MessageBus.STOREFRONT_QUEUE);
        assertThat(messages).singleElement();
        return messages.getFirst().messageAttributes().get("traceparent").stringValue();
    }

    private static String traceIdOf(String traceparent) {
        var matcher = TRACEPARENT_FORMAT.matcher(traceparent);
        assertThat(matcher.matches()).as("traceparent " + traceparent).isTrue();
        return matcher.group(1);
    }

    private static String loggedTraceId(String line) {
        var matcher = LOGGED_TRACE_ID.matcher(line);
        assertThat(matcher.find()).as("trace id in log line: " + line).isTrue();
        return matcher.group(1);
    }
}
