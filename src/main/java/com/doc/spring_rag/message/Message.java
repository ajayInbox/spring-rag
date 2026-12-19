package com.doc.spring_rag.message;

import com.doc.spring_rag.ai.chat.Chat;
import com.doc.spring_rag.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Entity
@Getter
@Setter
@NoArgsConstructor
public class Message extends BaseEntity {

    @ManyToOne
    @JoinColumn(nullable = false)
    private Chat chat;

    private UUID authorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MessageRole messageRole;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MessageStatus status = MessageStatus.COMPLETED;

    @Column(nullable = false)
    private long sequence;

    public static Message assistantMessage(Chat chat, String content,
                                               MessageStatus status, long sequence) {
        Message message = new Message();
        message.setChat(chat);
        message.setContent(content);
        message.setStatus(status);
        message.setSequence(sequence);
        message.setMessageRole(MessageRole.ASSISTANT);
        return message;
    }

    public static Message userMessage(Chat chat, String content,
                                           UUID authorId, long sequence) {
        Message message = new Message();
        message.setChat(chat);
        message.setContent(content);
        message.setAuthorId(authorId);
        message.setSequence(sequence);
        message.setMessageRole(MessageRole.USER);
        return message;
    }
}
