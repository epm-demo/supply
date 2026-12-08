package com.platform.supply.api.errors;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

@ExtendWith(OutputCaptureExtension.class)
class ApiExceptionHandlerTest {

    private static final String EMAIL = "jane.doe@example.com";
    private static final String DATABASE_MESSAGE =
            "ERROR: duplicate key value violates unique constraint \"uq_client_email\" Detail: Key (email)=(%s) already exists."
                    .formatted(EMAIL);


    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    void handleDataIntegrityViolation_shouldReturn409_whenUniqueConstraintViolated() {
        var problem = handler.handleDataIntegrityViolation(new DataIntegrityViolationException("uq_client_email"));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
    }

    @Test
    void handleDataIntegrityViolation_shouldNotLeakConstraintName_whenUniqueConstraintViolated() {
        var problem = handler.handleDataIntegrityViolation(new DataIntegrityViolationException("uq_client_email"));

        assertThat(problem.getDetail()).doesNotContain("uq_client_email");
    }

    @Test
    void handleDataIntegrityViolation_shouldLogConstraintNameWithoutEmail_whenUniqueConstraintViolated(
            CapturedOutput output) {
        handler.handleDataIntegrityViolation(emailViolation("uq_client_email"));

        assertThat(output.getAll())
                .contains("uq_client_email")
                .doesNotContain(EMAIL);
    }

    @Test
    void handleDataIntegrityViolation_shouldNotExposeEmailInResponse_whenUniqueConstraintViolated() {
        var problem = handler.handleDataIntegrityViolation(emailViolation("uq_client_email"));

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

    private static DataIntegrityViolationException emailViolation(String constraintName) {
        var cause = new ConstraintViolationException(DATABASE_MESSAGE, new SQLException(DATABASE_MESSAGE), constraintName);
        return new DataIntegrityViolationException(DATABASE_MESSAGE, cause);
    }
}
