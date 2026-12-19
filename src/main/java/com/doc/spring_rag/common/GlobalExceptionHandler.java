package com.doc.spring_rag.common;

import com.doc.spring_rag.security.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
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
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApiException(ApiException ex, HttpServletRequest request) {
        request.setAttribute(RequestIdFilter.ERROR_CODE_ATTR, ex.getCode());
        if (ex.getStatus().is5xxServerError()) {
            log.error("API error method={} path={} status={} code={} message={}",
                    LogUtils.sanitize(request.getMethod()),
                    LogUtils.sanitize(request.getRequestURI()),
                    ex.getStatus().value(),
                    ex.getCode(),
                    LogUtils.sanitize(ex.getMessage()),
                    ex);
        } else {
            log.warn("API error method={} path={} status={} code={} message={}",
                    LogUtils.sanitize(request.getMethod()),
                    LogUtils.sanitize(request.getRequestURI()),
                    ex.getStatus().value(),
                    ex.getCode(),
                    LogUtils.sanitize(ex.getMessage()));
        }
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
        log.warn("Validation failed method={} path={} errors={}",
                LogUtils.sanitize(request.getMethod()),
                LogUtils.sanitize(request.getRequestURI()),
                LogUtils.sanitize(message));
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
        log.warn("Malformed JSON request method={} path={} reason={}",
                LogUtils.sanitize(request.getMethod()),
                LogUtils.sanitize(request.getRequestURI()),
                LogUtils.sanitize(ex.getMessage()));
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
        log.error("Unhandled runtime exception method={} path={} type={} message={}",
                LogUtils.sanitize(request.getMethod()),
                LogUtils.sanitize(request.getRequestURI()),
                ex.getClass().getSimpleName(),
                LogUtils.sanitize(ex.getMessage()),
                ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError(
                        "CONFLICT",
                        ex.getMessage(),
                        RequestIdFilter.currentRequestId(request),
                        Instant.now()
                ));
    }
}
