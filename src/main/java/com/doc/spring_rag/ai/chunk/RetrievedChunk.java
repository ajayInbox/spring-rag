package com.doc.spring_rag.ai.chunk;

import java.util.UUID;

public record RetrievedChunk(
        UUID documentId,
        int chunkIndex,
        String content,
        double score,
        Integer pageNumber,
        Integer charStart,
        Integer charEnd
) { }
