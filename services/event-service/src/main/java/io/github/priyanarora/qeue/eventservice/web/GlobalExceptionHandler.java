package io.github.priyanarora.qeue.eventservice.web;

import jakarta.servlet.http.HttpServletRequest;
import org.hibernate.exception.DataException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;
import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;

/** Every error is a ProblemDetail, and Spring maps its own exceptions and ResponseStatusException. */
@RestControllerAdvice
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    // Postgres refuses a NUL in text with this SQLState
    private static final String INVALID_CHARACTER = "22021";

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> fields.putIfAbsent(error.getField(), error.getDefaultMessage()));
        ProblemDetail body = ex.getBody();
        body.setDetail("Validation failed");
        body.setProperty("fields", fields);
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException ex, HttpServletRequest request) {
        if (ex.getCause() instanceof DataException data && INVALID_CHARACTER.equals(data.getSQLState())) {
            return ProblemDetail.forStatusAndDetail(BAD_REQUEST, "Text contains a character that is not allowed");
        }

        return handleUnexpected(ex, request);
    }

    /** A lock wait, a statement or a pooled connection wait ran past its limit, so nothing changed. */
    @ExceptionHandler({TransientDataAccessException.class, CannotCreateTransactionException.class})
    ProblemDetail handleTransient(HttpServletRequest request) {
        log.warn("Busy action=transient_failure method={} path={}", request.getMethod(), request.getRequestURI());
        return ProblemDetail.forStatusAndDetail(SERVICE_UNAVAILABLE, "The service is busy. Try again shortly.");
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unexpected event-service error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return ProblemDetail.forStatusAndDetail(INTERNAL_SERVER_ERROR, "Unexpected server error");
    }
}
