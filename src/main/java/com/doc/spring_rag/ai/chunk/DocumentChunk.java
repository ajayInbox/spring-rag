package com.doc.spring_rag.ai.chunk;

import com.doc.spring_rag.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DocumentChunk extends BaseEntity {

    @Column(nullable = false, updatable = false)
    private UUID documentId;

    @Column(nullable = false, updatable = false)
    private int chunkIndex;

    @Column(nullable = false, updatable = false, columnDefinition = "TEXT")
    private String content;

    @Column(nullable = false, updatable = false)
    private int tokenCount;

    @Column(nullable = false, updatable = false)
    private int charStart;

    @Column(nullable = false, updatable = false)
    private int charEnd;

    @Column(updatable = false)
    private Integer pageNumber;

    public static DocumentChunk from(UUID documentId, Chunk chunk) {
        DocumentChunk documentChunk = new DocumentChunk();
        documentChunk.documentId = documentId;
        documentChunk.chunkIndex = chunk.chunkIndex();
        documentChunk.content = chunk.content();
        documentChunk.tokenCount = chunk.tokenCount();
        documentChunk.charStart = chunk.charStart();
        documentChunk.charEnd = chunk.charEnd();
        documentChunk.pageNumber = chunk.pageNumber();
        return documentChunk;
    }
}
