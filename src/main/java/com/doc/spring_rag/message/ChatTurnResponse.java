package com.doc.spring_rag.message;

import com.doc.spring_rag.ai.context.Citation;

import java.util.List;

public record ChatTurnResponse(
        MessageResponse user,
        MessageResponse assistant,
        List<Citation> citations,
        boolean grounded,
        boolean truncated
) {
}
