package com.doc.spring_rag.message;

import com.doc.spring_rag.ai.chat.Chat;
import com.doc.spring_rag.ai.chat.ChatRepository;
import com.doc.spring_rag.ai.chat.ChatService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MessageService {

    private final MessageRepository messageRepository;
    private final ChatService chatService;
    private final ChatRepository chatRepository;

    public Message create(UUID chatId, UUID ownerId, String content) {
        Chat chat = chatService.getChat(chatId, ownerId);
        long nextSeq = messageRepository.maxSeqForChat(chatId)+1;
        Message message = Message.userMessage(chat, content, ownerId, nextSeq);
        Message saved = messageRepository.save(message);
        chat.setMessageCount(chat.getMessageCount()+1);
        chat.setLastMessageAt(Instant.now());
        chatRepository.save(chat);
        return saved;
    }

    public Message appendAssistant(
            UUID chatId, UUID ownerId, String content,
            MessageStatus messageStatus
    ){
        Chat chat = chatService.getChat(chatId, ownerId);
        long nextSeq = messageRepository.maxSeqForChat(chatId)+1;
        Message message = Message.assistantMessage(chat, content, messageStatus, nextSeq);
        Message saved = messageRepository.save(message);
        chat.setMessageCount(chat.getMessageCount()+1);
        chat.setLastMessageAt(Instant.now());
        chatRepository.save(chat);
        return saved;
    }

    public List<Message> historyBefore(UUID chatId, long beforeSeq, int limit) {
        Pageable pageable = PageRequest.of(0, Math.max(0, limit));
        List<Message> newestFirst = messageRepository.findAllByChat_IdAndSequenceLessThanOrderBySequenceDesc(chatId, beforeSeq, pageable);
        List<Message> oldestFirst = new ArrayList<>(newestFirst);
        Collections.reverse(oldestFirst);
        return oldestFirst;
    }

    public CursorPage<Message> list(UUID chatId, UUID ownerId, Long afterSeq, int limit) {

        chatService.getChat(chatId, ownerId);
        int pageSize = Math.clamp(limit, 1, 100);
        Pageable pageable = PageRequest.of(0, pageSize+1);
        List<Message> fetched;
        if(afterSeq==null){
            fetched = messageRepository.findAllByChat_IdOrderBySequenceDesc(chatId, pageable);
        }else {
            fetched = messageRepository.findAllByChat_IdAndSequenceLessThanOrderBySequenceDesc(
                    chatId, afterSeq, pageable
            );
        }
        boolean hasMore = fetched.size()>pageSize;
        List<Message> page = hasMore ?  fetched.subList(0, pageSize) : fetched;
        Long nextCursor = page.isEmpty() ? null : page.get(page.size()-1).getSequence();
        return new CursorPage<>(page, nextCursor, hasMore);
    }
}
