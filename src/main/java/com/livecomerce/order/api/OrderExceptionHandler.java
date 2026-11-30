package com.livecomerce.order.api;

import com.livecomerce.order.domain.InvalidOrderFilterException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;

/** Order-module errors that carry a machine-readable {@code code} (other order errors are DomainExceptions). */
@SuppressWarnings("null") // URI.create() is never null; ProblemDetail.setType expects @NonNull
@RestControllerAdvice(basePackages = "com.livecomerce.order")
class OrderExceptionHandler {

    @ExceptionHandler(InvalidOrderFilterException.class)
    ProblemDetail handleInvalidFilter(InvalidOrderFilterException e) {
        var detail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
        detail.setType(URI.create("https://livecomerce.com/errors/invalid-order-filter"));
        detail.setProperty("code", InvalidOrderFilterException.CODE);
        return detail;
    }
}
