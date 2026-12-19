package com.doc.spring_rag.document.storage;

import java.time.Instant;

public record PreSignedUrl(
        String url,
        Instant expiredAt
) {
}
