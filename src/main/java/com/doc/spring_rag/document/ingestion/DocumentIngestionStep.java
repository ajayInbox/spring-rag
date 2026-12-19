package com.doc.spring_rag.document.ingestion;

import com.doc.spring_rag.ai.chunk.Chunk;
import com.doc.spring_rag.ai.chunk.Chunker;
import com.doc.spring_rag.ai.chunk.DocumentChunk;
import com.doc.spring_rag.ai.chunk.DocumentChunkRepository;
import com.doc.spring_rag.ai.embed.ChunkEmbeddingService;
import com.doc.spring_rag.common.LogUtils;
import com.doc.spring_rag.document.Document;
import com.doc.spring_rag.document.DocumentRepository;
import com.doc.spring_rag.document.DocumentStatus;
import com.doc.spring_rag.document.extract.ExtractionResult;
import com.doc.spring_rag.document.extract.PdfTextExtractor;
import com.doc.spring_rag.document.storage.B2StorageService;
import com.doc.spring_rag.document.storage.StorageKeyFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentIngestionStep {

    private final DocumentRepository documentRepository;
    private final B2StorageService b2StorageService;
    private final Chunker chunker;
    private final DocumentChunkRepository documentChunkRepository;
    private final PdfTextExtractor pdfTextExtractor;
    private final StorageKeyFactory storageKeyFactory;
    private final ChunkEmbeddingService chunkEmbeddingService;

    @Transactional
    public boolean extract(UUID documentId, UUID workspaceId){
        long startNanos = System.nanoTime();
        Document document = documentRepository.findByIdAndDeletedAtIsNull(documentId)
                .orElse(null);
        if (document == null){
            log.warn("Ingestion extract skipped: document not found or deleted documentId={}", documentId);
            return false;
        }
        document.setStatus(DocumentStatus.EXTRACTING);
        documentRepository.save(document);
        log.info("Ingestion step EXTRACT started documentId={} storageKey={}", documentId, document.getStorageKey());

        ExtractionResult result;
        try(InputStream stream = b2StorageService.get(document.getStorageKey())){
            result = pdfTextExtractor.extract(stream);
        } catch (IOException e) {
            log.error("Ingestion step EXTRACT IO failure documentId={} storageKey={}", documentId, document.getStorageKey(), e);
            throw new RuntimeException(e);
        }

        String extractedKey = storageKeyFactory.extractedKey(
                workspaceId,
                document.getId()
        );

        byte[] textBytes = result.text().getBytes(StandardCharsets.UTF_8);
        b2StorageService.put(
                extractedKey,
                new ByteArrayInputStream(textBytes),
                textBytes.length,
                "text/plain"

        );

        document.setExtractedKey(extractedKey);
        document.setPageCount(result.pageCount());
        document.setCharCount(result.charCount());
        document.setStatus(DocumentStatus.CHUNKING);
        documentRepository.save(document);
        log.info("Ingestion step EXTRACT completed documentId={} pages={} chars={} extractedKey={} durationMs={}",
                documentId, result.pageCount(), result.charCount(), extractedKey, LogUtils.elapsedMs(startNanos));
        return true;
    }

    @Transactional
    public void chunk(UUID documentId) {
        long startNanos = System.nanoTime();
        Document document = documentRepository.findByIdAndDeletedAtIsNull(documentId)
                .orElse(null);
        if (document == null) {
            log.warn("Ingestion chunk skipped: document not found or deleted documentId={}", documentId);
            return;
        }

        log.info("Ingestion step CHUNK started documentId={} extractedKey={}", documentId, document.getExtractedKey());
        String text = b2StorageService.getAsString(document.getExtractedKey());
        List<Chunk> chunks = chunker.chunk(text);

        documentChunkRepository.deleteByDocumentId(documentId);

        documentChunkRepository.saveAll(
                chunks.stream().map(
                        chunk -> DocumentChunk.from(
                                document.getId(),
                                chunk
                        )
                ).toList()
        );

        document.setStatus(DocumentStatus.EMBEDDING);
        documentRepository.save(document);
        int totalTokens = chunks.stream().mapToInt(Chunk::tokenCount).sum();
        log.info("Ingestion step CHUNK completed documentId={} chunkCount={} totalTokens={} durationMs={}",
                documentId, chunks.size(), totalTokens, LogUtils.elapsedMs(startNanos));

    }

    public boolean embedded(UUID documentId, UUID workspaceId){
        long startNanos = System.nanoTime();
        Document document = documentRepository.findByIdAndDeletedAtIsNull(documentId)
                .orElse(null);
        if (document == null) {
            log.warn("Ingestion embed skipped: document not found or deleted documentId={}", documentId);
            return false;
        }

        List<DocumentChunk> chunks = documentChunkRepository.findByDocumentIdOrderByChunkIndexAsc(
                documentId
        );
        log.info("Ingestion step EMBED started documentId={} workspaceId={} chunkCount={}",
                documentId, workspaceId, chunks.size());

        chunkEmbeddingService.embedDocument(
                documentId,
                workspaceId,
                chunks
        );

        log.info("Ingestion step EMBED completed documentId={} workspaceId={} chunkCount={} durationMs={}",
                documentId, workspaceId, chunks.size(), LogUtils.elapsedMs(startNanos));
        return true;
    }

    @Transactional
    public void markReady(UUID documentId){
        documentRepository.findByIdAndDeletedAtIsNull(documentId)
                .ifPresentOrElse(
                        document -> {
                            document.setStatus(DocumentStatus.READY);
                            documentRepository.save(document);
                            log.info("Document status updated documentId={} status=READY", documentId);
                        },
                        () -> log.warn("markReady skipped: document not found or deleted documentId={}", documentId)
                );
    }

    @Transactional
    public void markFailed(UUID documentId, Exception ex, String fallbackCode, String fallbackMessage){
        documentRepository.findByIdAndDeletedAtIsNull(documentId)
                .ifPresentOrElse(
                        document -> {
                            String message = ex.getMessage()!=null?ex.getMessage():fallbackMessage;
                            document.markFailed(fallbackCode, message);
                            documentRepository.save(document);
                            log.error("Document marked FAILED documentId={} errorCode={} message={}",
                                    documentId, fallbackCode, LogUtils.sanitize(message), ex);
                        },
                        () -> log.warn("markFailed skipped: document not found or deleted documentId={} errorCode={}",
                                documentId, fallbackCode)
                );
    }
}
