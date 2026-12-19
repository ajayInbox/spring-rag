package com.doc.spring_rag.ai.chat;

import com.doc.spring_rag.ai.chunk.ChunkRetrievalService;
import com.doc.spring_rag.ai.chunk.RetrievedChunk;
import com.doc.spring_rag.ai.context.ContextAssembler;
import com.doc.spring_rag.ai.context.PromptContext;
import com.doc.spring_rag.ai.token.TokenCounter;
import com.doc.spring_rag.config.ChatModelProperties;
import com.doc.spring_rag.message.Message;
import com.doc.spring_rag.message.MessageService;
import com.doc.spring_rag.message.MessageStatus;
import com.doc.spring_rag.workspace.Workspace;
import com.knuddels.jtokkit.api.EncodingType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RagAnswerServiceTest {

    @Test
    void trimmedHistoryKeepsNewestMessagesWithinBudgetInOldestFirstOrder() {
        ChatDocumentRepository chatDocumentRepository = mock(ChatDocumentRepository.class);
        ChunkRetrievalService chunkRetrievalService = mock(ChunkRetrievalService.class);
        MessageService messageService = mock(MessageService.class);
        TokenCounter tokenCounter = new TokenCounter();
        AnswerGenerator answerGenerator = mock(AnswerGenerator.class);

        String m1 = "oldest message " + "alpha ".repeat(12);
        String m2 = "middle message " + "beta ".repeat(5);
        String m3 = "newest reply " + "gamma ".repeat(5);
        int budget = tokenCounter.countToken(m2) + tokenCounter.countToken(m3);

        ChatModelProperties props = new ChatModelProperties(
                4000, 500, 200, budget, 0.0, EncodingType.O200K_BASE
        );
        ContextAssembler contextAssembler = new ContextAssembler(props, tokenCounter);

        RagAnswerService service = new RagAnswerService(
                chatDocumentRepository,
                chunkRetrievalService,
                messageService,
                tokenCounter,
                props,
                contextAssembler,
                answerGenerator
        );

        UUID workspaceId = UUID.randomUUID();
        UUID chatId = UUID.randomUUID();
        Workspace ws = Workspace.create(UUID.randomUUID(), "ws", "desc");
        ReflectionTestUtils.setField(ws, "id", workspaceId);
        Chat chat = Chat.create(ws, ws.getOwnerId(), "chat");
        ReflectionTestUtils.setField(chat, "id", chatId);

        Message userMsg = Message.userMessage(chat, "Current question", ws.getOwnerId(), 4);
        Message msg1 = Message.userMessage(chat, m1, ws.getOwnerId(), 1);
        Message msg2 = Message.assistantMessage(chat, m2, MessageStatus.COMPLETED, 2);
        Message msg3 = Message.userMessage(chat, m3, ws.getOwnerId(), 3);

        when(chatDocumentRepository.findAllById_ChatId(chatId)).thenReturn(List.of());
        when(chunkRetrievalService.retrievedChunks(any(), anyString(), any(), any()))
                .thenReturn(List.of(new RetrievedChunk(UUID.randomUUID(), 0, "relevant chunk", 0.9, 1, 0, 14)));
        when(messageService.historyBefore(any(), anyLong(), anyInt()))
                .thenReturn(List.of(msg1, msg2, msg3));
        when(answerGenerator.generate(anyString(), any(PromptContext.class), any()))
                .thenReturn("ok [1]");

        service.answer(chat, userMsg);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<org.springframework.ai.chat.messages.Message>> captor =
                ArgumentCaptor.forClass(List.class);
        verify(answerGenerator).generate(anyString(), any(PromptContext.class), captor.capture());

        List<org.springframework.ai.chat.messages.Message> kept = captor.getValue();
        assertEquals(2, kept.size());
        assertEquals(m2, kept.get(0).getText());
        assertEquals(m3, kept.get(1).getText());
    }
}
