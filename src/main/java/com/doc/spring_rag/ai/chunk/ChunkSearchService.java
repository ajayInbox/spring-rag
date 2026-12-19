package com.doc.spring_rag.ai.chunk;

import com.doc.spring_rag.workspace.WorkspaceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChunkSearchService {

    private final ChunkRetrievalService chunkRetrievalService;
    private final WorkspaceService workspaceService;

    public List<RetrievedChunk> searchChunks(UUID workspaceId, UUID ownerId,
                                             SearchChunkRequest request) {
        log.debug("Chunk search requested workspaceId={} ownerId={} scopeDocCount={} topK={} queryLength={}",
                workspaceId, ownerId,
                request.documentIds() == null ? 0 : request.documentIds().size(),
                request.topK(),
                request.query() == null ? 0 : request.query().length());
        workspaceService.getWorkspace(workspaceId, ownerId);
        return chunkRetrievalService.retrievedChunks(
                workspaceId,
                request.query(),
                request.documentIds(),
                request.topK()
        );
    }
}
