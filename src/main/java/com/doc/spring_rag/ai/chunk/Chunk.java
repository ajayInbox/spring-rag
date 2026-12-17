package com.doc.spring_rag.ai.chunk;

public record Chunk(
        int chunkIndex,
        String content,
        int tokenCount,
        int charStart,
        int charEnd,
        int pageNumber
) {
}
