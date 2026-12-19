package com.doc.spring_rag.ai.chat;

import com.doc.spring_rag.common.LogUtils;
import com.doc.spring_rag.message.Message;
import com.doc.spring_rag.message.MessageService;
import com.doc.spring_rag.message.MessageStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChatTurnService {

    private static final String FAILURE_REPLY = "Something went wrong, please try again";
    private final ChatService chatService;
    private final MessageService messageService;
    private final RagAnswerService ragAnswerService;


    public Turn ask(UUID chatId, UUID ownerId, String question){
        long startNanos = System.nanoTime();
        Chat chat = chatService.getChat(chatId, ownerId);
        UUID workspaceId = chat.getWorkspace().getId();

        Message userMsg = messageService.create(chatId, ownerId, question);
        log.info("Chat turn started chatId={} workspaceId={} ownerId={} userMessageId={} sequence={} questionLength={}",
                chatId, workspaceId, ownerId, userMsg.getId(), userMsg.getSequence(), question.length());

        GroundedAnswer answer;

        try {
            answer = ragAnswerService.answer(
                    chat, userMsg
            );
        } catch (Exception e) {
            log.error("Chat turn failed chatId={} workspaceId={} userMessageId={} durationMs={}",
                    chatId, workspaceId, userMsg.getId(), LogUtils.elapsedMs(startNanos), e);
            Message failed = messageService.appendAssistant(
                    chat.getId(),
                    ownerId,
                    FAILURE_REPLY,
                    MessageStatus.FAILED
            );
            return new Turn(
                    userMsg,
                    failed,
                    new GroundedAnswer(
                            FAILURE_REPLY,
                            List.of(),
                            false,
                            false
                    )
            );
        }
        Message assistantMsg = messageService.appendAssistant(
                chat.getId(),
                ownerId,
                answer.content(),
                MessageStatus.COMPLETED
        );
        log.info("Chat turn completed chatId={} workspaceId={} userMessageId={} assistantMessageId={} grounded={} citations={} truncated={} durationMs={}",
                chatId, workspaceId, userMsg.getId(), assistantMsg.getId(),
                answer.grounded(), answer.citations().size(), answer.truncated(), LogUtils.elapsedMs(startNanos));

        return new Turn(
                userMsg,
                assistantMsg,
                answer
        );
    }
}
