package com.platform.supply.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

class ApiExceptionHandlerTest {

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
}
