package com.doc.spring_rag.document.ingestion;

import com.doc.spring_rag.ai.chunk.Chunk;
import com.doc.spring_rag.ai.chunk.Chunker;
import com.doc.spring_rag.ai.chunk.DocumentChunk;
import com.doc.spring_rag.ai.chunk.DocumentChunkRepository;
import com.doc.spring_rag.ai.embed.ChunkEmbeddingService;
import com.doc.spring_rag.document.Document;
import com.doc.spring_rag.document.DocumentRepository;
import com.doc.spring_rag.document.DocumentStatus;
import com.doc.spring_rag.document.extract.ExtractionResult;
import com.doc.spring_rag.document.extract.PdfTextExtractor;
import com.doc.spring_rag.document.storage.B2StorageService;
import com.doc.spring_rag.document.storage.StorageKeyFactory;
import lombok.RequiredArgsConstructor;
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

        Document document = documentRepository.findByIdAndDeletedAtIsNull(documentId)
                .orElse(null);
        if (document == null){return false;}
        document.setStatus(DocumentStatus.EXTRACTING);
        documentRepository.save(document);

        ExtractionResult result;
        try(InputStream stream = b2StorageService.get(document.getStorageKey())){
            result = pdfTextExtractor.extract(stream);
        } catch (IOException e) {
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
        return true;
    }

    @Transactional
    public void chunk(UUID documentId) {
        Document document = documentRepository.findByIdAndDeletedAtIsNull(documentId)
                .orElse(null);
        if (document == null) {return;}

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

    }

    public boolean embedded(UUID documentId, UUID workspaceId){
        Document document = documentRepository.findByIdAndDeletedAtIsNull(documentId)
                .orElse(null);
        if (document == null) {return false;}

        List<DocumentChunk> chunks = documentChunkRepository.findByDocumentIdOrderByChunkIndexAsc(
                documentId
        );

        chunkEmbeddingService.embedDocument(
                documentId,
                workspaceId,
                chunks
        );

        return true;
    }

    @Transactional
    public void markReady(UUID documentId){
        documentRepository.findByIdAndDeletedAtIsNull(documentId)
                .ifPresent(
                        document -> {
                            document.setStatus(DocumentStatus.READY);
                            documentRepository.save(document);
                        }
                );
    }

    @Transactional
    public void markFailed(UUID documentId, Exception ex, String fallbackCode, String fallbackMessage){
        documentRepository.findByIdAndDeletedAtIsNull(documentId)
                .ifPresent(
                        document -> {
                            String message = ex.getMessage()!=null?ex.getMessage():fallbackMessage;
                            document.markFailed(fallbackCode, message);
                            documentRepository.save(document);
                        }
                );
    }
}
