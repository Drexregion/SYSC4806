package ca.carletonu.controllers;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

/**
 * Logs every exception a page controller lets escape, then rethrows it so
 * Spring Boot still sets the status and renders templates/error.html.
 *
 * Client errors such as a 404 for a stale id get one line. Anything else is a
 * bug, so it is logged with its stack trace, which is the only way to diagnose
 * a 500 from the Azure log stream: the page itself never shows the exception.
 *
 * Scoped to this package so Spring Data REST keeps its own JSON error handling
 * under /api.
 */
@ControllerAdvice(basePackageClasses = ErrorLoggingAdvice.class)
public class ErrorLoggingAdvice {

    private static final Logger log = LoggerFactory.getLogger(ErrorLoggingAdvice.class);

    @ExceptionHandler(Exception.class)
    public void logAndRethrow(Exception exception, HttpServletRequest request) throws Exception {
        if (exception instanceof ErrorResponse response && response.getStatusCode().is4xxClientError()) {
            log.warn("{} {} -> {}: {}", request.getMethod(), request.getRequestURI(),
                    response.getStatusCode().value(), exception.getMessage());
        } else if (exception instanceof TypeMismatchException) {
            log.warn("{} {} -> 400: {}", request.getMethod(), request.getRequestURI(), exception.getMessage());
        } else {
            log.error("{} {} failed", request.getMethod(), request.getRequestURI(), exception);
        }
        throw exception;
    }
}
