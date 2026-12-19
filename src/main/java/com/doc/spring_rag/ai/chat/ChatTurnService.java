package com.doc.spring_rag.ai.chat;

import com.doc.spring_rag.message.Message;
import com.doc.spring_rag.message.MessageService;
import com.doc.spring_rag.message.MessageStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ChatTurnService {

    private static final String FAILURE_REPLY = "Something went wrong, please try again";
    private final ChatService chatService;
    private final MessageService messageService;
    private final RagAnswerService ragAnswerService;


    public Turn ask(UUID chatId, UUID ownerId, String question){

        Chat chat = chatService.getChat(chatId, ownerId);

        Message userMsg = messageService.create(chatId, ownerId, question);

        GroundedAnswer answer;

        try {
            answer = ragAnswerService.answer(
                    chat, userMsg
            );
        } catch (Exception e) {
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

        return new Turn(
                userMsg,
                assistantMsg,
                answer
        );
    }
}
