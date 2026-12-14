package com.doc.spring_rag.document;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.limits")
public record LimitProperties (
        long maxFileBytes,
        long workspaceBytes,
        int maxPdfPages
){}
