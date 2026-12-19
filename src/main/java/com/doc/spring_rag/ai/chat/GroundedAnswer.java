package com.doc.spring_rag.ai.chat;

import com.doc.spring_rag.ai.context.Citation;

import java.util.List;

public record GroundedAnswer(
        String content,
        List<Citation> citations,
        boolean grounded,
        boolean truncated
) {
}
