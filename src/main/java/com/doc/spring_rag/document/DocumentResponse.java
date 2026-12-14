package com.doc.spring_rag.document;

import java.time.Instant;
import java.util.UUID;

public record DocumentResponse(
        UUID documentId,
        String displayName,
        String originalFileName,
        SourceType sourceType,
        String mimeType,
        long sizeBytes,
        DocumentStatus status,
        Integer pageCount,
        Integer charCount,
        String errorCode,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt
) {

    public static DocumentResponse create(Document document){
        return new DocumentResponse(
                document.getId(),
                document.getDisplayName(),
                document.getOriginalFileName(),
                document.getSourceType(),
                document.getMimeType(),
                document.getSizeBytes(),
                document.getStatus(),
                document.getPageCount(),
                document.getCharCount(),
                document.getErrorCode(),
                document.getErrorMessage(),
                document.getCreatedAt(),
                document.getUpdateAt()
        );
    }
}
