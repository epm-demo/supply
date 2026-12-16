package com.platform.supply.api.errors;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import com.platform.supply.api.bulkhead.ProductCallsBusyFixture;
import com.platform.supply.fixture.LogCapture;
import com.platform.supply.logging.LogEvent;
import java.sql.SQLException;
import java.time.Duration;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

@ExtendWith(OutputCaptureExtension.class)
class ApiExceptionHandlerTest {

    private static final String EMAIL = "jane.doe@example.com";
    private static final String DATABASE_MESSAGE = "ERROR: duplicate key value violates unique constraint \"uq_client_email\" Detail: Key (email)=(%s) already exists."
            .formatted(EMAIL);

    private static final Duration MAX_WAIT = Duration.ofSeconds(10);

    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    void handleDataIntegrityViolation_shouldLogConstraintNameWithoutEmail_whenUniqueConstraintViolated(
            CapturedOutput output) {
        handler.handleDataIntegrityViolation(emailViolation("uq_client_email"));

        assertThat(output.getAll())
                .contains("uq_client_email")
                .doesNotContain(EMAIL);
    }

    @Test
    void handleDataIntegrityViolation_shouldReturn409WithoutEmailOrConstraintName_whenUniqueConstraintViolated() {
        var problem = handler.handleDataIntegrityViolation(emailViolation("uq_client_email"));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
        assertThat(problem.toString())
                .doesNotContain(EMAIL)
                .doesNotContain("uq_client_email");
    }

    @Test
    void handleDataIntegrityViolation_shouldLogUnknownConstraint_whenCauseChainHasNoConstraintName(
            CapturedOutput output) {
        handler.handleDataIntegrityViolation(emailViolation(null));

        assertThat(output.getAll())
                .contains("unknown")
                .doesNotContain(EMAIL);
    }

    @Test
    void handleConcurrentModification_shouldReturn409_whenEntityChangedConcurrently() {
        var problem = handler.handleConcurrentModification(new OptimisticLockingFailureException("stale version"));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
    }

    @Test
    void handleProductCallsBusy_shouldReturn503WithRetryAfterFiveSeconds_whenProductCallsOverLimit() {
        var response = handler.handleProductCallsBusy(ProductCallsBusyFixture.overLimitAfter(MAX_WAIT));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("5");
    }

    @Test
    void handleProductCallsBusy_shouldReturnServiceUnavailableProblem_whenProductCallsOverLimit() {
        var response = handler.handleProductCallsBusy(ProductCallsBusyFixture.overLimitAfter(MAX_WAIT));

        assertThat(response.getBody()).isNotNull()
                .satisfies(problem -> {
                    assertThat(problem.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
                    assertThat(problem.getTitle()).isEqualTo("Service Unavailable");
                    assertThat(problem.getDetail()).isEqualTo("Too many product calls are in progress; retry later");
                });
    }

    @Test
    void handleProductCallsBusy_shouldLogOneWarnWithoutStackTrace_whenProductCallsOverLimit() {
        try (var logs = LogCapture.of(ApiExceptionHandler.class)) {
            handler.handleProductCallsBusy(ProductCallsBusyFixture.overLimitAfter(MAX_WAIT));

            assertThat(logs.eventsNamed(LogEvent.PRODUCT_CALL_OVER_LIMIT.name()))
                    .singleElement()
                    .satisfies(event -> {
                        assertThat(event.getLevel()).isEqualTo(Level.WARN);
                        assertThat(event.getThrowableProxy()).isNull();
                        assertThat(LogCapture.fields(event))
                                .containsEntry("reason", "No product call slot became free within 10000 ms");
                    });
        }
    }

    private static DataIntegrityViolationException emailViolation(String constraintName) {
        var cause = new ConstraintViolationException(DATABASE_MESSAGE, new SQLException(DATABASE_MESSAGE),
                constraintName);
        return new DataIntegrityViolationException(DATABASE_MESSAGE, cause);
    }
}
