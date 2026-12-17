package com.doc.spring_rag.ai.embed;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class ChunkVectorMetadata {

    public static final String DOCUMENT_ID = "documentId";
    public static final String WORKSPACE_ID = "workspaceId";
    public static final String CHUNK_INDEX = "chunkIndex";
    public static final String PAGE_NUMBER = "pageNumber";
    public static final String CHAR_START = "charStart";
    public static final String CHAR_END = "charEnd";

    private ChunkVectorMetadata() {}

    public static String vectorId(UUID documentId, int chunkIndex) {

        return UUID.nameUUIDFromBytes(
                (documentId + ":" + chunkIndex).getBytes(StandardCharsets.UTF_8)
        ).toString();
    }
}
