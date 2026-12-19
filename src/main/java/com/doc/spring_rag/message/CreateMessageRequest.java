package com.doc.spring_rag.message;

import jakarta.validation.constraints.NotBlank;

public record CreateMessageRequest(
        @NotBlank String content
) {
}
