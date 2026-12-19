package com.doc.spring_rag.config;

import com.knuddels.jtokkit.api.EncodingType;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.chat")
public record ChatModelProperties(
        int contextWindow,
        int maxOutputTokens,
        int systemPromptReserve,
        int historyBudget,
        double minEvidenceScore,
        EncodingType encoding
) {
}
