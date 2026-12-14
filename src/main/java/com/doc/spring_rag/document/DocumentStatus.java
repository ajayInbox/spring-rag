package com.doc.spring_rag.document;

public enum DocumentStatus {

    PENDING,
    CHUNKING,
    UPLOADED,
    EXTRACTING,
    EMBEDDING,
    READY,
    COMPLETED,
    FAILED

}
