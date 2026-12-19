package com.doc.spring_rag.ai.embed;

import com.doc.spring_rag.ai.chunk.DocumentChunk;
import com.doc.spring_rag.common.LogUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChunkEmbeddingService {

    private final VectorStore vectorStore;
    private final EmbeddingProperties embeddingProperties;

    public void embedDocument(UUID documentId,
                              UUID workspaceId,
                              List<DocumentChunk> documentChunks) {
        long startNanos = System.nanoTime();
        deleteDocumentEmbedding(documentId);
        if (documentChunks.isEmpty()) {
            log.info("Skipped embedding: no chunks found documentId={} workspaceId={}", documentId, workspaceId);
            return;
        }

        int batchSize = Math.max(embeddingProperties.batchSize(), 1);
        int totalBatches = (documentChunks.size() + batchSize - 1) / batchSize;
        log.info("Embedding document chunks documentId={} workspaceId={} chunkCount={} batchSize={} batches={}",
                documentId, workspaceId, documentChunks.size(), batchSize, totalBatches);

        int batchIndex = 0;
        for(int from = 0; from < documentChunks.size(); from += batchSize) {
            batchIndex++;
            long batchStart = System.nanoTime();
            int to = Math.min(from + batchSize, documentChunks.size());
            List<Document> documents = toDocument(
                    documentId,
                    workspaceId,
                    documentChunks.subList(from, to)
            );
            vectorStore.add(documents);
            log.debug("Embedded chunk batch documentId={} batch={}/{} batchSize={} durationMs={}",
                    documentId, batchIndex, totalBatches, documents.size(), LogUtils.elapsedMs(batchStart));
        }

        log.info("Finished embedding document documentId={} workspaceId={} chunkCount={} batches={} durationMs={}",
                documentId, workspaceId, documentChunks.size(), totalBatches, LogUtils.elapsedMs(startNanos));
    }

    public void deleteDocumentEmbedding(UUID documentId) {
        long startNanos = System.nanoTime();
        Filter.Expression byDoc = new FilterExpressionBuilder()
                .eq(ChunkVectorMetadata.DOCUMENT_ID, documentId.toString())
                .build();

        vectorStore.delete(byDoc);
        log.info("Deleted vector embeddings for documentId={} durationMs={}", documentId, LogUtils.elapsedMs(startNanos));
    }

    private List<Document> toDocument(UUID documentId,
                                      UUID workspaceId,
                                      List<DocumentChunk> documentChunks) {

        List<Document> documents = new ArrayList<>(documentChunks.size());

        for (DocumentChunk documentChunk : documentChunks) {
            Map<String, Object> metaData = createMetaData(documentId, workspaceId, documentChunk);

            Document document = Document.builder()
                    .id(ChunkVectorMetadata.vectorId(
                            documentId,
                            documentChunk.getChunkIndex()
                    ))
                    .text(documentChunk.getContent())
                    .metadata(metaData)
                    .build();
            documents.add(document);
        }
        return documents;
    }

    private static @NonNull Map<String, Object> createMetaData(UUID documentId, UUID workspaceId, DocumentChunk documentChunk) {
        Map<String, Object> metaData = new HashMap<>();
        metaData.put(ChunkVectorMetadata.DOCUMENT_ID, documentId.toString());
        metaData.put(ChunkVectorMetadata.WORKSPACE_ID, workspaceId.toString());
        metaData.put(ChunkVectorMetadata.CHUNK_INDEX, documentChunk.getChunkIndex());
        metaData.put(ChunkVectorMetadata.CHAR_START, documentChunk.getCharStart());
        metaData.put(ChunkVectorMetadata.CHAR_END, documentChunk.getCharEnd());
        if(documentChunk.getPageNumber()!=null){
            metaData.put(ChunkVectorMetadata.PAGE_NUMBER, documentChunk.getPageNumber());
        }
        return metaData;
    }
}
