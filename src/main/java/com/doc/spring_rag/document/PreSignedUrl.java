package com.doc.spring_rag.document;

import java.time.Instant;

public record PreSignedUrl(
        String url,
        Instant expiredAt
) {
}
