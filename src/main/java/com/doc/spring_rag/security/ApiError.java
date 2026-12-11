package com.doc.spring_rag.security;

import java.time.Instant;

public record ApiError(
    String code,
    String message,
    String requestId,
    Instant timestamp
) {
}