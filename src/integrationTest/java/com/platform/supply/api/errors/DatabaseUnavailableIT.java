package com.platform.supply.api.errors;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.supply.support.TestTokenIssuer;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
class DatabaseUnavailableIT {

    private static final Duration MAX_RESPONSE_TIME = Duration.ofSeconds(10);

    private static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:17");

    @Autowired
    private MockMvcTester mvc;

    private boolean databasePaused;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        DATABASE.start();
        registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
        registry.add("spring.datasource.username", DATABASE::getUsername);
        registry.add("spring.datasource.password", DATABASE::getPassword);
        registry.add("supply.aws.topic-arn", () -> "arn:aws:sns:us-east-1:000000000000:events");
        registry.add("supply.security.issuer-uri", () -> TestTokenIssuer.instance().issuerUri());
        registry.add("supply.outbox.enabled", () -> "false");
        registry.add("supply.consumer.enabled", () -> "false");
    }

    @AfterEach
    void resumeDatabase() {
        if (databasePaused) {
            DATABASE.getDockerClient()
                    .unpauseContainerCmd(DATABASE.getContainerId())
                    .exec();
        }
    }

    @Test
    void listCategories_shouldAnswer503ProblemWithinSeconds_whenDatabaseUnreachable() {
        pauseDatabase();
        var startedAt = System.nanoTime();

        var result = mvc.get()
                .uri("/categories")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestTokenIssuer.instance().validToken())
                .exchange();

        var elapsed = Duration.ofNanos(System.nanoTime() - startedAt);
        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(result).bodyJson()
                .extractingPath("$.status")
                .asNumber()
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
        assertThat(elapsed).isLessThan(MAX_RESPONSE_TIME);
    }

    private void pauseDatabase() {
        DATABASE.getDockerClient()
                .pauseContainerCmd(DATABASE.getContainerId())
                .exec();
        databasePaused = true;
    }
}
