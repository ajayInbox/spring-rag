package com.doc.spring_rag.ai.chunk;

import java.util.UUID;

public record RetrievedChunkResponse(
        UUID documentId,
        int chunkIndex,
        String content,
        double score,
        Integer pageNumber,
        Integer charStart,
        Integer charEnd
) {

    public static RetrievedChunkResponse from(RetrievedChunk retrievedChunk) {
        return new RetrievedChunkResponse(
                retrievedChunk.documentId(),
                retrievedChunk.chunkIndex(),
                retrievedChunk.content(),
                retrievedChunk.score(),
                retrievedChunk.pageNumber(),
                retrievedChunk.charStart(),
                retrievedChunk.charEnd()
        );
    }
}
