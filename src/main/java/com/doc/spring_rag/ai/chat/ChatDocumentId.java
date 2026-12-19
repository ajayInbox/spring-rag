package com.doc.spring_rag.ai.chat;

import jakarta.persistence.Embeddable;
import lombok.*;

import java.io.Serializable;
import java.util.UUID;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class ChatDocumentId implements Serializable {

    private UUID chatId;
    private UUID documentId;

}
