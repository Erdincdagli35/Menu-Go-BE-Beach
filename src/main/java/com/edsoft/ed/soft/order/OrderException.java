package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;

import java.util.List;

public class OrderException extends RuntimeException {
    private final HttpStatus status;
    private final List<String> errors;

    public OrderException(HttpStatus status, List<String> errors) {
        super(String.join("; ", errors));
        this.status = status;
        this.errors = errors;
    }

    public OrderException(HttpStatus status, String error) {
        this(status, List.of(error));
    }

    public HttpStatus getStatus() { return status; }
    public List<String> getErrors() { return errors; }
}
