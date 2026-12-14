package com.doc.spring_rag.document;

public record DocumentContentResponse(
        String content,
        int offset,
        int length,
        int totalLength
) {
}
