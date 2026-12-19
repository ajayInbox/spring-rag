package com.doc.spring_rag.ai.context;

import com.doc.spring_rag.ai.chunk.RetrievedChunk;

import java.util.UUID;

public record Citation(
        int marker,
        UUID documentId,
        int chunkIndex,
        Integer pageNumber,
        Integer charStart,
        Integer charEnd,
        double score
) {

    public static Citation from(int marker, RetrievedChunk retrievedChunk) {
        return new Citation(
                marker,
                retrievedChunk.documentId(),
                retrievedChunk.chunkIndex(),
                retrievedChunk.pageNumber(),
                retrievedChunk.charStart(),
                retrievedChunk.charEnd(),
                retrievedChunk.score()
        );
    }
}
