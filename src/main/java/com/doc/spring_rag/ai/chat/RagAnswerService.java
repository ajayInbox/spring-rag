package com.doc.spring_rag.ai.chat;

import com.doc.spring_rag.ai.chunk.ChunkRetrievalService;
import com.doc.spring_rag.ai.chunk.RetrievedChunk;
import com.doc.spring_rag.ai.context.ContextAssembler;
import com.doc.spring_rag.ai.context.PromptContext;
import com.doc.spring_rag.ai.token.TokenCounter;
import com.doc.spring_rag.common.LogUtils;
import com.doc.spring_rag.config.ChatModelProperties;
import com.doc.spring_rag.message.Message;
import com.doc.spring_rag.message.MessageRole;
import com.doc.spring_rag.message.MessageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class RagAnswerService {

    private static final int HISTORY_MSG_LIMIT = 20;
    private final ChatDocumentRepository chatDocumentRepository;
    private final ChunkRetrievalService chunkRetrievalService;
    private final MessageService messageService;
    private final TokenCounter tokenCounter;
    private final ChatModelProperties  chatModelProperties;
    private final ContextAssembler  contextAssembler;
    private final AnswerGenerator answerGenerator;
    private static final String NO_EVIDENCE_REPLY = """
            I couldn't find anything in this workspace's document that answer your questions.
            Try rephrasing the question or check attached document.
            """;

    public GroundedAnswer answer(Chat chat, Message userMessage){
        long startNanos = System.nanoTime();
        String question = userMessage.getContent();
        UUID workspaceId = chat.getWorkspace().getId();

        List<UUID> scopes = retrievalScope(chat.getId());

        List<RetrievedChunk> chunks = chunkRetrievalService.retrievedChunks(
                workspaceId,
                question,
                scopes,
                null
        );

        List<org.springframework.ai.chat.messages.Message> msgHistory = trimmedHistory(chat.getId(), userMessage.getSequence());
        int historyToken = msgHistory.stream()
                .mapToInt(msg -> tokenCounter.countToken(msg.getText()))
                .sum();

        PromptContext context = contextAssembler.assemble(
                question,
                chunks,
                historyToken
        );
        if(!context.grounded()){
            log.info("RAG answer ungrounded (no evidence) chatId={} workspaceId={} scopeDocCount={} retrievedChunks={} historyMessages={} historyTokens={} durationMs={}",
                    chat.getId(), workspaceId, scopes.size(), chunks.size(), msgHistory.size(), historyToken, LogUtils.elapsedMs(startNanos));
            return new  GroundedAnswer(NO_EVIDENCE_REPLY, List.of(), false, false);
        }

        String content = answerGenerator.generate(
                question,
                context,
                msgHistory
        );

        log.info("RAG answer generated chatId={} workspaceId={} scopeDocCount={} retrievedChunks={} citations={} truncated={} historyMessages={} historyTokens={} durationMs={}",
                chat.getId(), workspaceId, scopes.size(), chunks.size(), context.citations().size(),
                context.truncated(), msgHistory.size(), historyToken, LogUtils.elapsedMs(startNanos));
        return new GroundedAnswer(content, context.citations(), true, context.truncated());

    }

    private List<org.springframework.ai.chat.messages.Message> trimmedHistory(
            UUID chatId, long beforeSeq
    ){
        List<Message> messages = messageService.historyBefore(
                chatId, beforeSeq, HISTORY_MSG_LIMIT
        );

        int spent = 0;
        List<org.springframework.ai.chat.messages.Message> keep = new ArrayList<>();
        for (int i = messages.size() - 1; i >= 0; i--) {
            Message message = messages.get(i);
            int cost = tokenCounter.countToken(message.getContent());
            if (spent + cost > chatModelProperties.historyBudget()) {
                break;
            }
            keep.add(toSpringAiMessage(message));
            spent += cost;
        }
        Collections.reverse(keep);
        log.debug("Trimmed chat history chatId={} beforeSeq={} fetched={} kept={} spentTokens={} budget={}",
                chatId, beforeSeq, messages.size(), keep.size(), spent, chatModelProperties.historyBudget());
        return keep;
    }

    private org.springframework.ai.chat.messages.Message toSpringAiMessage(Message message) {
        return message.getMessageRole()== MessageRole.ASSISTANT ? new AssistantMessage(message.getContent()) : new UserMessage(message.getContent());
    }

    private List<UUID> retrievalScope(UUID chatId) {
        return chatDocumentRepository.findAllById_ChatId(chatId)
                .stream().map(ChatDocument::getId)
                .map(ChatDocumentId::getDocumentId)
                .toList();
    }
}
