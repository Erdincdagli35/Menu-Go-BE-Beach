package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;

import java.util.List;

public class OrderException extends RuntimeException {
    private final HttpStatus status;
    private final List<String> errors;
    private final Long retryAfterSeconds;

    public OrderException(HttpStatus status, List<String> errors) {
        this(status, errors, null);
    }

    public OrderException(HttpStatus status, String error) {
        this(status, List.of(error), null);
    }

    public OrderException(HttpStatus status, String error, Long retryAfterSeconds) {
        this(status, List.of(error), retryAfterSeconds);
    }

    private OrderException(HttpStatus status, List<String> errors, Long retryAfterSeconds) {
        super(String.join("; ", errors));
        this.status = status;
        this.errors = errors;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public HttpStatus getStatus() { return status; }
    public List<String> getErrors() { return errors; }
    public Long getRetryAfterSeconds() { return retryAfterSeconds; }
}
