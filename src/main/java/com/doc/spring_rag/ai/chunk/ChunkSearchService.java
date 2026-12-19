package com.doc.spring_rag.ai.chunk;

import com.doc.spring_rag.workspace.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ChunkSearchService {

    private final ChunkRetrievalService chunkRetrievalService;
    private final WorkspaceService workspaceService;

    public List<RetrievedChunk> searchChunks(UUID workspaceId, UUID ownerId,
                                             SearchChunkRequest request) {

        workspaceService.getWorkspace(workspaceId, ownerId);
        return chunkRetrievalService.retrievedChunks(
                workspaceId,
                request.query(),
                request.documentIds(),
                request.topK()
        );
    }
}
