package com.doc.spring_rag.ai.chat;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;
import java.util.UUID;

public record AttachDocumentRequest(
        @NotEmpty List<UUID> documentIds
) {
}
