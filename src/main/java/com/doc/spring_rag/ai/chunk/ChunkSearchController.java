package com.doc.spring_rag.ai.chunk;

import com.doc.spring_rag.security.AuthenticatedUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class ChunkSearchController {

    private final ChunkSearchService chunkSearchService;

    @PostMapping("/workspaces/{wId}/search")
    public ResponseEntity<List<RetrievedChunkResponse>> search(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("wId") UUID wId,
            @Valid @RequestBody SearchChunkRequest searchRequest

            ){

        List<RetrievedChunk> retrievedChunks = chunkSearchService.searchChunks(
                wId,
                user.userId(),
                searchRequest
        );

        return ResponseEntity.ok(retrievedChunks.stream().map(
                RetrievedChunkResponse::from
        ).toList());
    }
}
