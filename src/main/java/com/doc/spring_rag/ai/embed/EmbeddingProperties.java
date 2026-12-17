package com.doc.spring_rag.ai.embed;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.embedding")
public record EmbeddingProperties(
        int batchSize
) {
}
