package com.doc.spring_rag.message;

import java.time.Instant;
import java.util.UUID;

public record MessageResponse(
        UUID id,
        String role,
        String content,
        String status,
        long seq,
        Instant createdAt
) {

    public static  MessageResponse of(Message message) {
        return new MessageResponse(
                message.getId(),
                message.getMessageRole().name(),
                message.getContent(),
                message.getStatus().name(),
                message.getSequence(),
                message.getCreatedAt()
        );
    }
}
