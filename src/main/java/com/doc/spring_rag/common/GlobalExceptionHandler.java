package com.doc.spring_rag.common;

import com.doc.spring_rag.security.ApiError;
import com.doc.spring_rag.security.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.stream.Collectors;

/**
 * Translates domain and request-validation exceptions into consistent {@link ApiError} responses.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApiException(ApiException ex, HttpServletRequest request) {
        request.setAttribute(RequestIdFilter.ERROR_CODE_ATTR, ex.getCode());
        return ResponseEntity.status(ex.getStatus())
                .body(new ApiError(
                        ex.getCode(),
                        ex.getMessage(),
                        RequestIdFilter.currentRequestId(request),
                        Instant.now()
                ));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .collect(Collectors.joining(", "));
        if (message.isBlank()) {
            message = "Validation failed";
        }
        request.setAttribute(RequestIdFilter.ERROR_CODE_ATTR, "VALIDATION_ERROR");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiError(
                        "VALIDATION_ERROR",
                        message,
                        RequestIdFilter.currentRequestId(request),
                        Instant.now()
                ));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleMalformedRequest(HttpMessageNotReadableException ex, HttpServletRequest request) {
        request.setAttribute(RequestIdFilter.ERROR_CODE_ATTR, "MALFORMED_REQUEST");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiError(
                        "MALFORMED_REQUEST",
                        "Malformed JSON request body",
                        RequestIdFilter.currentRequestId(request),
                        Instant.now()
                ));
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ApiError> handleRuntimeException(RuntimeException ex, HttpServletRequest request) {
        request.setAttribute(RequestIdFilter.ERROR_CODE_ATTR, "MALFORMED_REQUEST");
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError(
                        "CONFLICT",
                        ex.getMessage(),
                        RequestIdFilter.currentRequestId(request),
                        Instant.now()
                ));
    }
}
