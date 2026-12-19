package com.doc.spring_rag.message;

import com.doc.spring_rag.ai.chat.Chat;
import com.doc.spring_rag.ai.chat.ChatRepository;
import com.doc.spring_rag.ai.chat.ChatService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
@Slf4j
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
        log.info("Saved USER message chatId={} messageId={} sequence={} contentLength={}",
                chatId, saved.getId(), saved.getSequence(), content == null ? 0 : content.length());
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
        log.info("Saved ASSISTANT message chatId={} messageId={} sequence={} status={} contentLength={}",
                chatId, saved.getId(), saved.getSequence(), messageStatus, content == null ? 0 : content.length());
        return saved;
    }

    public List<Message> historyBefore(UUID chatId, long beforeSeq, int limit) {
        Pageable pageable = PageRequest.of(0, Math.max(0, limit));
        List<Message> newestFirst = messageRepository.findAllByChat_IdAndSequenceLessThanOrderBySequenceDesc(chatId, beforeSeq, pageable);
        List<Message> oldestFirst = new ArrayList<>(newestFirst);
        Collections.reverse(oldestFirst);
        log.debug("Loaded chat history chatId={} beforeSeq={} limit={} returned={}",
                chatId, beforeSeq, limit, oldestFirst.size());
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
        log.debug("Listed messages chatId={} beforeSeq={} limit={} returned={} hasMore={} nextCursor={}",
                chatId, afterSeq, pageSize, page.size(), hasMore, nextCursor);
        return new CursorPage<>(page, nextCursor, hasMore);
    }
}
