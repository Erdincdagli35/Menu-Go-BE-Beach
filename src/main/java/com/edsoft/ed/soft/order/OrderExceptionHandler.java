package com.edsoft.ed.soft.order;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;
import java.util.Map;

@RestControllerAdvice(assignableTypes = {
        OrderController.class, CustomerSessionController.class, LocationController.class,
        StaffManagementController.class, OrderPreparationController.class
})
public class OrderExceptionHandler {

    @ExceptionHandler(OrderException.class)
    ResponseEntity<Map<String, Object>> handle(OrderException ex) {
        HttpHeaders headers = new HttpHeaders();
        if (ex.getRetryAfterSeconds() != null) {
            headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()));
        }
        return body(ex.getStatus(), ex.getErrors(), headers);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> malformed(HttpMessageNotReadableException ex) {
        return body(HttpStatus.BAD_REQUEST, List.of("Malformed JSON request body"));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, Object>> badParam(MethodArgumentTypeMismatchException ex) {
        return body(HttpStatus.BAD_REQUEST, List.of("Invalid value for parameter " + ex.getName()));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<Map<String, Object>> mediaType(HttpMediaTypeNotSupportedException ex) {
        return body(HttpStatus.UNSUPPORTED_MEDIA_TYPE, List.of("Content-Type must be application/json"));
    }

    private ResponseEntity<Map<String, Object>> body(HttpStatus status, List<String> errors) {
        return body(status, errors, new HttpHeaders());
    }

    private ResponseEntity<Map<String, Object>> body(HttpStatus status, List<String> errors, HttpHeaders headers) {
        return ResponseEntity.status(status).headers(headers).body(Map.of(
                "status", status.value(), "error", status.getReasonPhrase(), "messages", errors));
    }
}
