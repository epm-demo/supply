package com.platform.supply.api.errors;

import com.platform.supply.entities.order.OrderNotPendingException;
import com.platform.supply.logging.LogEvent;
import com.platform.supply.service.exceptions.InvalidOrderDecisionException;
import com.platform.supply.service.exceptions.ResourceConflictException;
import com.platform.supply.service.exceptions.ResourceNotFoundException;
import jakarta.persistence.PersistenceException;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleNotFound(ResourceNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(ResourceConflictException.class)
    public ProblemDetail handleConflict(ResourceConflictException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(OrderNotPendingException.class)
    public ProblemDetail handleOrderNotPending(OrderNotPendingException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(InvalidOrderDecisionException.class)
    public ProblemDetail handleInvalidOrderDecision(InvalidOrderDecisionException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ProblemDetail handleConcurrentModification(OptimisticLockingFailureException exception) {
        log.atInfo()
                .addKeyValue("event", LogEvent.CONCURRENT_MODIFICATION_REJECTED)
                .addKeyValue("reason", exception.getMessage())
                .log("Concurrent modification rejected");
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "The resource was changed by another request; reload it and retry");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException exception) {
        log.atWarn()
                .addKeyValue("event", LogEvent.CONSTRAINT_VIOLATION)
                .addKeyValue("constraint", constraintName(exception))
                .log("Request violated a database constraint");
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "The request conflicts with existing data");
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class, PersistenceException.class})
    public ProblemDetail handleDatabaseFailure(RuntimeException exception) {
        if (!DatabaseConnectionFailures.isCausedByLostConnection(exception)) {
            throw exception;
        }
        log.atError()
                .addKeyValue("event", LogEvent.DATABASE_UNAVAILABLE)
                .setCause(exception)
                .log("Database unavailable, request answered with 503");
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "The service is temporarily unavailable; retry later");
    }

    private static String constraintName(DataIntegrityViolationException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation && violation.getConstraintName() != null) {
                return violation.getConstraintName();
            }
        }
        return "unknown";
    }
}
