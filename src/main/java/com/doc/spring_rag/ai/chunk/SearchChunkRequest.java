package com.doc.spring_rag.ai.chunk;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

import java.util.List;
import java.util.UUID;

public record SearchChunkRequest(
        @NotBlank String query,
        List<UUID> documentIds,
        @Positive Integer topK
) {
}
