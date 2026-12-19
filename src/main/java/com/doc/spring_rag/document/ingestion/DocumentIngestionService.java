package com.doc.spring_rag.document.ingestion;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DocumentIngestionService {

    private final DocumentIngestionStep documentIngestionStep;

    @Async("applicationTaskExecutor")
    public void ingestDocument(UUID documentId, UUID workspaceId) {

        // extract text from pdf
        try{
            boolean extracted = documentIngestionStep.extract(documentId, workspaceId);
            if(!extracted){
                throw new RuntimeException("Failed to extract document");
            }
        } catch (RuntimeException e) {
            documentIngestionStep.markFailed(
                    documentId,
                    e,
                    "EXTRACTION_FAILED",
                    "Failed to extract the text"
            );
            return;
        }

        // create chunk from extracted text

        try{
            documentIngestionStep.chunk(documentId);
        }catch(RuntimeException e){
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
            if(!documentIngestionStep.embedded(documentId, workspaceId)){
                throw new RuntimeException("Embedding of extracted text failed");
            }
        }catch (RuntimeException e){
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
    }
}
