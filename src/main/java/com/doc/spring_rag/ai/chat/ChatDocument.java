package com.doc.spring_rag.ai.chat;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Getter @Setter
@NoArgsConstructor
public class ChatDocument {

    @EmbeddedId
    private ChatDocumentId id;

    @Column(nullable = false)
    private UUID attachedBy;

    @Column(nullable = false)
    private Instant attachedAt =  Instant.now();

    public static ChatDocument create(UUID chatId,
                                      UUID documentId,
                                      UUID attachedBy){

        ChatDocument chatDocument = new ChatDocument();
        chatDocument.id = new ChatDocumentId(chatId,documentId);
        chatDocument.attachedBy = attachedBy;
        chatDocument.attachedAt = Instant.now();
        return chatDocument;
    }
}
