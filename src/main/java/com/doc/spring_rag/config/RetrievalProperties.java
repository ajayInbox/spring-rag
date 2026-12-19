package com.doc.spring_rag.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.retrieval")
public record RetrievalProperties(
        int topK,
        int maxTopK,
        double similarityThreshold
) {
}
