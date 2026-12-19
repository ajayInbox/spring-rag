package com.doc.spring_rag.ai.chat;

import com.doc.spring_rag.message.Message;

public record Turn(
        Message userMsg,
        Message assistantMsg,
        GroundedAnswer answer
) {
}
