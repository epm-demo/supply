package com.platform.supply.tracing;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.support.DatabaseFixture.OrderRow;
import com.platform.supply.support.IntegrationTest;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.trace.data.EventData;
import io.opentelemetry.sdk.trace.data.SpanData;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@Import(JdbcTracingIT.SpanRecording.class)
class JdbcTracingIT extends IntegrationTest {

    private static final AttributeKey<String> DB_SYSTEM = AttributeKey.stringKey("db.system.name");
    private static final AttributeKey<String> QUERY_TEXT = AttributeKey.stringKey("db.query.text");
    private static final AttributeKey<String> BULKHEAD_ACQUIRED = AttributeKey.stringKey("supply.bulkhead.acquired");
    private static final String SECRET_EXTERNAL_ID = "SKU-SECRET-4711";
    private static final String SECRET_NAME = "Confidential oil 4711";
    private static final String OUTBOX_TASK = "OutboxPublishScheduler.publishPendingEvents";

    @Autowired
    private RecordedSpans spans;

    @Autowired
    private ScheduledTaskHolder scheduledTasks;

    private final String traceId = HexFormat.of().formatHex(randomBytes(16));

    @BeforeEach
    void clearSpans() {
        spans.clear();
    }

    @Test
    void getProduct_shouldRecordQuerySpansInRequestTrace_whenProductRead() {
        var productId = database.insertProduct("SKU-TRACED");

        var result = traced(mvc.get().uri("/products/{id}", productId)).exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(querySpans()).isNotEmpty()
                .allSatisfy(span -> assertThat(span.getParentSpanContext().isValid()).isTrue());
    }

    @Test
    void getProduct_shouldRecordQueryTextWithPlaceholder_whenQueryBindsProductId() {
        var productId = database.insertProduct("SKU-PLACEHOLDER");

        traced(mvc.get().uri("/products/{id}", productId)).exchange();

        assertThat(querySpans()).extracting(span -> span.getAttributes().get(QUERY_TEXT))
                .anySatisfy(query -> assertThat(query).contains("from product ").endsWith("where p1_0.id=?"))
                .noneSatisfy(query -> assertThat(query).contains(productId.toString()));
    }

    @Test
    void createProduct_shouldKeepParameterValuesOutOfDatabaseSpans_whenRowsInserted() {
        var result = createSecretProduct();

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(databaseSpans()).isNotEmpty()
                .flatExtracting(span -> span.getAttributes().asMap().values())
                .map(String::valueOf)
                .noneSatisfy(value -> assertThat(value).containsAnyOf(SECRET_EXTERNAL_ID, SECRET_NAME));
    }

    @Test
    void createProduct_shouldRecordInsertWithPlaceholdersOnly_whenProductInserted() {
        createSecretProduct();

        assertThat(querySpans()).extracting(span -> span.getAttributes().get(QUERY_TEXT))
                .filteredOn(query -> query.startsWith("insert into product "))
                .singleElement()
                .satisfies(query -> assertThat(query).endsWith("values (?,?,?,?,?,?,?)"));
    }

    @Test
    void getProduct_shouldRecordConnectionSpanWithAcquiredEvent_whenConnectionTakenFromPool() {
        var productId = database.insertProduct("SKU-POOL");

        traced(mvc.get().uri("/products/{id}", productId)).exchange();

        assertThat(spansNamed("connection")).singleElement()
                .satisfies(span -> assertThat(span.getEvents()).extracting(EventData::getName)
                        .startsWith("acquired"));
    }

    @Test
    void scheduledOutboxPoll_shouldRecordNoDatabaseSpans_whenItPublishesPendingEvents() {
        assertThat(createSecretProduct()).hasStatus(HttpStatus.CREATED);
        spans.clear();

        outboxPollTask().run();

        assertThat(database.outboxRows()).allSatisfy(row -> assertThat(row.sentAt()).isPresent());
        assertThat(spans.all()).noneSatisfy(span -> assertThat(span.getAttributes().get(DB_SYSTEM)).isNotNull());
    }

    @Test
    void healthCheck_shouldRecordNoDatabaseSpans_whenUnauthenticatedCategoriesProbeAnswered() {
        var result = withTraceparent(mvc.get().uri("/categories")).exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(spans.inTrace(traceId)).isNotEmpty();
        assertThat(databaseSpans()).isEmpty();
    }

    @Test
    void getProduct_shouldRecordOneAcquiredBulkheadWaitSpan_whenPermitFree() {
        var productId = database.insertProduct("SKU-WAIT");

        traced(mvc.get().uri("/products/{id}", productId)).exchange();

        assertThat(spansNamed("bulkhead wait")).singleElement()
                .satisfies(span -> assertThat(span.getAttributes().get(BULKHEAD_ACQUIRED)).isEqualTo("true"));
    }

    @Test
    void listOrders_shouldRecordOneAcquiredBulkheadWaitSpan_whenPermitFree() {
        var result = traced(mvc.get().uri("/orders")).exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(spansNamed("bulkhead wait")).singleElement()
                .satisfies(span -> assertThat(span.getAttributes().get(BULKHEAD_ACQUIRED)).isEqualTo("true"));
    }

    @Test
    void patchOrder_shouldRecordNoBulkheadWaitSpan_whenOrderWriteBypassesBulkhead() {
        var orderId = insertPendingOrder();

        var result = traced(mvc.patch().uri("/orders/{id}", orderId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(Map.of("status", "ACCEPTED")))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(spansNamed("bulkhead wait")).isEmpty();
    }

    private UUID insertPendingOrder() {
        var productId = database.insertProduct("SKU-ORDER-WRITE");
        var clientId = database.insertClient("CL-ORDER-WRITE", database.insertPriceType("PT-ORDER-WRITE"));
        return database.insertOrder(new OrderRow("SF-ORDER-WRITE", clientId, productId, "PENDING", Instant.now()));
    }

    private MvcTestResult createSecretProduct() {
        return traced(mvc.post().uri("/products"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(Map.of("externalId", SECRET_EXTERNAL_ID,
                        "categoryId", categoryId, "name", SECRET_NAME, "baseUnitName", "bottle")))
                .exchange();
    }

    private MockMvcRequestBuilder traced(MockMvcRequestBuilder request) {
        return withTraceparent(request).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.validToken());
    }

    private MockMvcRequestBuilder withTraceparent(MockMvcRequestBuilder request) {
        var parentSpanId = HexFormat.of().formatHex(randomBytes(8));
        return request.header("traceparent", "00-" + traceId + "-" + parentSpanId + "-01");
    }

    private Runnable outboxPollTask() {
        return scheduledTasks.getScheduledTasks()
                .stream()
                .map(task -> task.getTask().getRunnable())
                .filter(runnable -> runnable.toString().contains(OUTBOX_TASK))
                .findFirst()
                .orElseThrow();
    }

    private List<SpanData> databaseSpans() {
        return spans.inTrace(traceId).stream().filter(span -> span.getAttributes().get(DB_SYSTEM) != null).toList();
    }

    private List<SpanData> querySpans() {
        return spans.inTrace(traceId).stream().filter(span -> span.getAttributes().get(QUERY_TEXT) != null).toList();
    }

    private List<SpanData> spansNamed(String name) {
        return spans.inTrace(traceId).stream().filter(span -> name.equals(span.getName())).toList();
    }

    private static byte[] randomBytes(int length) {
        var bytes = new byte[length];
        ThreadLocalRandom.current().nextBytes(bytes);
        return bytes;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class SpanRecording {

        @Bean
        RecordedSpans recordedSpans() {
            return new RecordedSpans();
        }
    }
}
