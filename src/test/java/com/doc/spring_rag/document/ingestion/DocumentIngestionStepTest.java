package com.doc.spring_rag.document.ingestion;

import com.doc.spring_rag.ai.chat.ChatDocumentRepository;
import com.doc.spring_rag.ai.chat.ChatRepository;
import com.doc.spring_rag.ai.chunk.Chunk;
import com.doc.spring_rag.ai.chunk.DocumentChunk;
import com.doc.spring_rag.ai.chunk.DocumentChunkRepository;
import com.doc.spring_rag.ai.chunk.PdfChunker;
import com.doc.spring_rag.ai.embed.ChunkEmbeddingService;
import com.doc.spring_rag.document.Document;
import com.doc.spring_rag.document.DocumentRepository;
import com.doc.spring_rag.document.DocumentStatus;
import com.doc.spring_rag.document.SourceType;
import com.doc.spring_rag.document.extract.ExtractionResult;
import com.doc.spring_rag.document.extract.PdfTextExtractor;
import com.doc.spring_rag.document.storage.B2StorageService;
import com.doc.spring_rag.message.MessageRepository;
import com.doc.spring_rag.workspace.Workspace;
import com.doc.spring_rag.workspace.WorkspaceRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@SpringBootTest
class DocumentIngestionStepTest {

    @Autowired
    private DocumentIngestionStep documentIngestionStep;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private ChatDocumentRepository chatDocumentRepository;

    @Autowired
    private MessageRepository messageRepository;

    @Autowired
    private ChatRepository chatRepository;

    @Autowired
    private DocumentChunkRepository documentChunkRepository;

    @Autowired
    private WorkspaceRepository workspaceRepository;

    @Autowired
    private PdfTextExtractor pdfTextExtractor;

    @Autowired
    private PdfChunker pdfChunker;

    @MockitoBean
    private B2StorageService b2StorageService;

    @MockitoBean
    private ChunkEmbeddingService chunkEmbeddingService;

    @BeforeEach
    void setUp() {
        chatDocumentRepository.deleteAll();
        messageRepository.deleteAll();
        chatRepository.deleteAll();
        documentChunkRepository.deleteAll();
        documentRepository.deleteAll();
        workspaceRepository.deleteAll();
    }

    @Test
    void chunkAndMarkFailedPersistLongTextBeyond255Characters() {
        UUID ownerId = UUID.randomUUID();
        Workspace workspace = workspaceRepository.save(Workspace.create(ownerId, "ws", "desc"));
        Document document = documentRepository.save(Document.create(
                workspace,
                ownerId,
                "long.pdf",
                "long.pdf",
                SourceType.PDF,
                "application/pdf",
                1024L,
                "checksum",
                "bucket",
                "w/1/d/1/original/long.pdf"
        ));
        document.setExtractedKey("w/1/d/1/derived/extracted.txt");
        document = documentRepository.save(document);

        String longText = "Spring RAG documentation content for testing chunk persistence beyond 255 characters. ".repeat(10);
        when(b2StorageService.getAsString("w/1/d/1/derived/extracted.txt")).thenReturn(longText);

        documentIngestionStep.chunk(document.getId());

        List<DocumentChunk> savedChunks = documentChunkRepository.findByDocumentIdOrderByChunkIndexAsc(document.getId());
        assertEquals(1, savedChunks.size());
        assertTrue(savedChunks.getFirst().getContent().length() > 255);

        String longError = "Detailed failure reason: " + "x".repeat(400);
        documentIngestionStep.markFailed(document.getId(), new RuntimeException(longError), "CHUNKING_FAILED", "fallback");

        Document failed = documentRepository.findById(document.getId()).orElseThrow();
        assertEquals(DocumentStatus.FAILED, failed.getStatus());
        assertEquals("CHUNKING_FAILED", failed.getErrorCode());
        assertEquals(longError, failed.getErrorMessage());
    }

    @Test
    void multiPagePdfExtractionAndChunkingPreservePageBoundariesAndOffsets() throws Exception {
        byte[] pdfBytes;
        try (PDDocument pdf = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (int i = 1; i <= 3; i++) {
                PDPage page = new PDPage();
                pdf.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(pdf, page)) {
                    cs.beginText();
                    cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    cs.newLineAtOffset(50, 700);
                    cs.showText("Page " + i + " content " + "word ".repeat(40));
                    cs.endText();
                }
            }
            pdf.save(out);
            pdfBytes = out.toByteArray();
        }

        ExtractionResult extracted = pdfTextExtractor.extract(new ByteArrayInputStream(pdfBytes));
        assertEquals(3, extracted.pageCount());

        List<Chunk> chunks = pdfChunker.chunk(extracted.text());
        assertEquals(3, chunks.size());
        assertEquals(1, chunks.get(0).pageNumber());
        assertEquals(2, chunks.get(1).pageNumber());
        assertEquals(3, chunks.get(2).pageNumber());
        assertTrue(chunks.get(2).charStart() > chunks.get(1).charEnd());
    }
}
