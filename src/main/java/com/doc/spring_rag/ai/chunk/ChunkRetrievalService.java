package com.doc.spring_rag.ai.chunk;

import com.doc.spring_rag.ai.embed.ChunkVectorMetadata;
import com.doc.spring_rag.config.RetrievalProperties;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ChunkRetrievalService {

    private final RetrievalProperties  retrievalProperties;
    private final VectorStore vectorStore;

    public List<RetrievedChunk> retrievedChunks(
            UUID workspaceId, String query,
            List<UUID> documentIds, Integer topK
    ){
        if(query == null || query.isBlank()){
            throw new IllegalArgumentException("query is null or empty");
        }

        int limit = resolveTopK(topK);

        SearchRequest searchRequest = SearchRequest.builder()
                .query(query)
                .topK(limit)
                .similarityThreshold(retrievalProperties.similarityThreshold())
                .filterExpression(filterExpression(workspaceId, documentIds))
                .build();

        List<Document> documents = vectorStore.similaritySearch(searchRequest);
        if(documents == null || documents.isEmpty()){
            return Collections.emptyList();
        }
        return documents.stream().map(ChunkRetrievalService::toRetrievedChunk).toList();
    }

    private Filter.Expression filterExpression(UUID workspaceId, List<UUID> documentIds) {

        FilterExpressionBuilder builder =  new FilterExpressionBuilder();
        FilterExpressionBuilder.Op scope = builder.eq(
                ChunkVectorMetadata.WORKSPACE_ID, workspaceId.toString()
        );

        if(documentIds != null && !documentIds.isEmpty()){
            List<Object> ids = documentIds.stream()
                    .<Object>map(UUID::toString).toList();
            scope = builder.and(scope, builder.in(ChunkVectorMetadata.DOCUMENT_ID, ids));
        }
        return scope.build();
    }

    private int resolveTopK(Integer topK) {
        int value = topK!=null?topK:retrievalProperties.topK();
        return Math.clamp(value,1,retrievalProperties.maxTopK());
    }

    private static RetrievedChunk toRetrievedChunk(Document doc){
        Map<String,Object> metadata = doc.getMetadata();
        return new RetrievedChunk(
                UUID.fromString((String) metadata.get(ChunkVectorMetadata.DOCUMENT_ID)),
                intValue(metadata.get(ChunkVectorMetadata.CHUNK_INDEX)),
                doc.getText(),
                doc.getScore() != null ? doc.getScore() : 0d,
                nullableInt(
                        metadata.get(ChunkVectorMetadata.PAGE_NUMBER)
                ),
                nullableInt(
                        metadata.get(ChunkVectorMetadata.CHAR_START)
                ),
                nullableInt(
                        metadata.get(ChunkVectorMetadata.CHAR_END)
                )
        );
    }

    private static int intValue(Object value){
        return value instanceof Number number ? ((Number) value).intValue() : 0;
    }

    private static Integer nullableInt(Object value){
        return value instanceof Number number ? number.intValue() : null;
    }
}
