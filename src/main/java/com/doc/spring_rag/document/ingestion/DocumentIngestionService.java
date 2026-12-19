package com.doc.spring_rag.document.ingestion;

import com.doc.spring_rag.common.LogUtils;
import com.doc.spring_rag.security.RequestIdFilter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentIngestionService {

    private final DocumentIngestionStep documentIngestionStep;

    @Async("applicationTaskExecutor")
    public void ingestDocument(UUID documentId, UUID workspaceId) {
        Map<String, String> previousMdc = MDC.getCopyOfContextMap();
        long startNanos = System.nanoTime();
        MDC.put(RequestIdFilter.WORKSPACE_ID_MDC_KEY, workspaceId.toString());
        MDC.put(RequestIdFilter.DOCUMENT_ID_MDC_KEY, documentId.toString());

        log.info("Ingestion pipeline started documentId={} workspaceId={}", documentId, workspaceId);
        try {
            // extract text from pdf
            try {
                boolean extracted = documentIngestionStep.extract(documentId, workspaceId);
                if (!extracted) {
                    throw new RuntimeException("Failed to extract document");
                }
            } catch (RuntimeException e) {
                log.error("Ingestion failed at EXTRACT step documentId={} workspaceId={} durationMs={}",
                        documentId, workspaceId, LogUtils.elapsedMs(startNanos), e);
                documentIngestionStep.markFailed(
                        documentId,
                        e,
                        "EXTRACTION_FAILED",
                        "Failed to extract the text"
                );
                return;
            }

            // create chunk from extracted text
            try {
                documentIngestionStep.chunk(documentId);
            } catch (RuntimeException e) {
                log.error("Ingestion failed at CHUNK step documentId={} workspaceId={} durationMs={}",
                        documentId, workspaceId, LogUtils.elapsedMs(startNanos), e);
                documentIngestionStep.markFailed(
                        documentId,
                        e,
                        "CHUNKING_FAILED",
                        "Failed to create chunks from extracted text"
                );
                return;
            }

            // create embedding for chunks
            try {
                if (!documentIngestionStep.embedded(documentId, workspaceId)) {
                    throw new RuntimeException("Embedding of extracted text failed");
                }
            } catch (RuntimeException e) {
                log.error("Ingestion failed at EMBED step documentId={} workspaceId={} durationMs={}",
                        documentId, workspaceId, LogUtils.elapsedMs(startNanos), e);
                documentIngestionStep.markFailed(
                        documentId,
                        e,
                        "EMBEDDING_FAILED",
                        "Embedding of extracted text failed"
                );
                return;
            }

            // updated document as ready
            documentIngestionStep.markReady(documentId);
            log.info("Ingestion pipeline completed documentId={} workspaceId={} totalDurationMs={}",
                    documentId, workspaceId, LogUtils.elapsedMs(startNanos));
        } finally {
            if (previousMdc != null) {
                MDC.setContextMap(previousMdc);
            } else {
                MDC.clear();
            }
        }
    }
}
