package com.doc.spring_rag.ai.context;

import com.doc.spring_rag.ai.chunk.RetrievedChunk;
import com.doc.spring_rag.ai.token.TokenCounter;
import com.doc.spring_rag.config.ChatModelProperties;
import com.knuddels.jtokkit.api.EncodingType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContextAssemblerTest {

    private final TokenCounter tokenCounter = new TokenCounter();

    private ContextAssembler assembler(int contextWindow, int maxOutput, int systemReserve, int historyBudget, double minScore) {
        ChatModelProperties props = new ChatModelProperties(
                contextWindow,
                maxOutput,
                systemReserve,
                historyBudget,
                minScore,
                EncodingType.O200K_BASE
        );
        return new ContextAssembler(props, tokenCounter);
    }

    @Test
    void returnsNoEvidenceWhenChunksNullEmptyOrBelowMinScore() {
        ContextAssembler assembler = assembler(2000, 200, 100, 200, 0.5);

        PromptContext nullResult = assembler.assemble("question", null, 0);
        assertFalse(nullResult.grounded());
        assertEquals(0, nullResult.chunksConsidered());
        assertTrue(nullResult.citations().isEmpty());

        PromptContext emptyResult = assembler.assemble("question", List.of(), 0);
        assertFalse(emptyResult.grounded());
        assertEquals(0, emptyResult.chunksConsidered());

        RetrievedChunk lowScore = new RetrievedChunk(UUID.randomUUID(), 0, "low relevance", 0.3, 1, 0, 13);
        PromptContext lowResult = assembler.assemble("question", List.of(lowScore), 0);
        assertFalse(lowResult.grounded());
        assertEquals(1, lowResult.chunksConsidered());
        assertEquals(1, lowResult.chunksOmitted());
        assertTrue(lowResult.truncated());
    }

    @Test
    void ordersAdmittedChunksByDocumentAndIndexAndAssignsSequentialMarkers() {
        ContextAssembler assembler = assembler(2000, 200, 100, 200, 0.2);

        UUID docA = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID docB = UUID.fromString("00000000-0000-0000-0000-000000000002");

        RetrievedChunk chunkB0 = new RetrievedChunk(docB, 0, "chunk from doc B", 0.95, 2, 0, 16);
        RetrievedChunk chunkA1 = new RetrievedChunk(docA, 1, "second chunk doc A", 0.85, 3, 20, 38);
        RetrievedChunk chunkA0 = new RetrievedChunk(docA, 0, "first chunk doc A", 0.60, null, 0, 17);
        RetrievedChunk filtered = new RetrievedChunk(docB, 1, "below threshold", 0.10, 4, 0, 15);

        PromptContext context = assembler.assemble("What happened?", List.of(chunkB0, chunkA1, chunkA0, filtered), 0);

        assertTrue(context.grounded());
        assertEquals(4, context.chunksConsidered());
        assertEquals(1, context.chunksOmitted());
        assertTrue(context.truncated());
        assertEquals(3, context.citations().size());

        assertEquals(1, context.citations().get(0).marker());
        assertEquals(docA, context.citations().get(0).documentId());
        assertEquals(0, context.citations().get(0).chunkIndex());

        assertEquals(2, context.citations().get(1).marker());
        assertEquals(docA, context.citations().get(1).documentId());
        assertEquals(1, context.citations().get(1).chunkIndex());

        assertEquals(3, context.citations().get(2).marker());
        assertEquals(docB, context.citations().get(2).documentId());
        assertEquals(0, context.citations().get(2).chunkIndex());

        assertTrue(context.text().contains("[1] ( document 00000000)"));
        assertTrue(context.text().contains("[2] ( document 00000000, page 3)"));
        assertTrue(context.text().contains("[3] ( document 00000000, page 2)"));
    }

    @Test
    void omitsChunksThatExceedBudgetAndStillAdmitsSmallerChunks() {
        String longText = "alpha ".repeat(120);
        String shortText = "tiny fact";
        int shortCost = tokenCounter.countToken(shortText) + 16;
        // Budget fits short chunk but not long chunk
        ContextAssembler assembler = assembler(shortCost + 30, 0, 0, 0, 0.0);

        RetrievedChunk highScoreHuge = new RetrievedChunk(UUID.randomUUID(), 0, longText, 0.99, 1, 0, longText.length());
        RetrievedChunk lowerScoreTiny = new RetrievedChunk(UUID.randomUUID(), 1, shortText, 0.70, 2, 0, shortText.length());

        PromptContext context = assembler.assemble("q", List.of(highScoreHuge, lowerScoreTiny), 0);

        assertTrue(context.grounded());
        assertEquals(2, context.chunksConsidered());
        assertEquals(1, context.chunksOmitted());
        assertTrue(context.truncated());
        assertEquals(1, context.citations().size());
        assertEquals(1, context.citations().get(0).chunkIndex());
    }

    @Test
    void throwsWhenNoBudgetLeftOrNoChunkFits() {
        ContextAssembler zeroBudget = assembler(100, 60, 50, 0, 0.0);
        RetrievedChunk chunk = new RetrievedChunk(UUID.randomUUID(), 0, "hello world", 0.9, 1, 0, 11);
        assertThrows(RuntimeException.class, () -> zeroBudget.assemble("question", List.of(chunk), 0));

        ContextAssembler tightBudget = assembler(20, 0, 0, 0, 0.0);
        RetrievedChunk largeChunk = new RetrievedChunk(UUID.randomUUID(), 0, "word ".repeat(30), 0.9, 1, 0, 150);
        assertThrows(RuntimeException.class, () -> tightBudget.assemble("q", List.of(largeChunk), 0));
    }
}
