package com.platform.supply.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureTracing
public abstract class IntegrationTest {

    protected static final Duration QUEUE_SETTLE_TIMEOUT = Duration.ofSeconds(15);

    @Autowired
    protected MockMvcTester mvc;

    @Autowired
    protected JsonMapper jsonMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    protected DatabaseFixture database;

    protected UUID categoryId;

    protected final MessageBus bus = MessageBus.instance();

    protected final TestTokenIssuer tokens = TestTokenIssuer.instance();

    @DynamicPropertySource
    static void containerProperties(DynamicPropertyRegistry registry) {
        MessageBus.instance();
        registry.add("spring.datasource.url", TestContainers.POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", TestContainers.POSTGRES::getUsername);
        registry.add("spring.datasource.password", TestContainers.POSTGRES::getPassword);
        registry.add("spring.cloud.aws.endpoint", TestContainers::motoEndpoint);
        registry.add("spring.cloud.aws.region.static", () -> TestContainers.AWS_REGION);
        registry.add("spring.cloud.aws.credentials.access-key", () -> TestContainers.AWS_ACCESS_KEY);
        registry.add("spring.cloud.aws.credentials.secret-key", () -> TestContainers.AWS_SECRET_KEY);
        registry.add("supply.aws.topic-arn", () -> "");
        registry.add("supply.aws.topic-name", () -> MessageBus.TOPIC_NAME);
        registry.add("supply.aws.queue-name", () -> MessageBus.SUPPLY_QUEUE);
        registry.add("supply.security.issuer-uri", () -> TestTokenIssuer.instance().issuerUri());
        registry.add("supply.outbox.enabled", () -> "true");
        registry.add("supply.outbox.poll-interval", () -> "1h");
        registry.add("supply.outbox.batch-size", () -> "10");
        registry.add("supply.consumer.enabled", () -> "true");
        registry.add("spring.cloud.aws.sqs.listener.poll-timeout", () -> "1s");
    }

    @BeforeEach
    void resetState() {
        bus.drainAll();
        await()
                .atMost(QUEUE_SETTLE_TIMEOUT)
                .until(() -> bus.isDrained(MessageBus.SUPPLY_QUEUE));
        database = new DatabaseFixture(jdbcTemplate);
        database.truncateAll();
        categoryId = database.insertCategory("CAT-DEFAULT");
    }

    protected MvcTestResult get(String uri, Object... uriVariables) {
        return mvc.get()
                .uri(uri, uriVariables)
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .exchange();
    }

    protected MvcTestResult delete(String uri, Object... uriVariables) {
        return mvc.delete()
                .uri(uri, uriVariables)
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .exchange();
    }

    protected MvcTestResult post(Map<String, ?> body, String uri, Object... uriVariables) {
        return mvc.post()
                .uri(uri, uriVariables)
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body))
                .exchange();
    }

    protected MvcTestResult put(Map<String, ?> body, String uri, Object... uriVariables) {
        return mvc.put()
                .uri(uri, uriVariables)
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body))
                .exchange();
    }

    protected MvcTestResult patch(Map<String, ?> body, String uri, Object... uriVariables) {
        return mvc.patch()
                .uri(uri, uriVariables)
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body))
                .exchange();
    }

    protected JsonNode body(MvcTestResult result) {
        try {
            return jsonMapper.readTree(result.getResponse().getContentAsString());
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("Response body is not readable", e);
        }
    }

    protected JsonNode json(String content) {
        return jsonMapper.readTree(content);
    }

    protected void assertEnvelope(JsonNode envelope, String eventType) {
        assertThat(envelope.path("eventType").asString()).isEqualTo(eventType);
        assertThat(envelope.path("version").asInt()).isEqualTo(1);
        assertThat(UUID.fromString(envelope.path("eventId").asString())).isNotNull();
        assertThat(Instant.parse(envelope.path("occurredAt").asString())).isBeforeOrEqualTo(Instant.now());
    }

    private String bearer() {
        return "Bearer " + tokens.validToken();
    }
}
