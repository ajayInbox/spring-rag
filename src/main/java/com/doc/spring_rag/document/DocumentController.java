package com.doc.spring_rag.document;

import com.doc.spring_rag.common.PageResponse;
import com.doc.spring_rag.document.storage.PreSignedUrl;
import com.doc.spring_rag.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class DocumentController {

    private final DocumentService documentService;

    @PostMapping("/workspace/{wId}/documents/upload")
    public ResponseEntity<DocumentResponse> upload(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("wId") UUID wId,
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) String displayName
            ){

        Document doc = documentService.upload(
                wId,
                file,
                displayName,
                user.userId()
        );
        return ResponseEntity.ok(DocumentResponse.create(doc));
    }

    @GetMapping("/workspace/{wId}/documents")
    public ResponseEntity<PageResponse<DocumentResponse>> list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("wId") UUID wId,
            @RequestParam(value = "status", required = false) DocumentStatus status,
            @RequestParam(value = "sourceType", required = false) SourceType sourceType,
            @RequestParam(value = "query", required = false) String q, Pageable pageable
    ){

        var search = documentService.search(
                wId,
                user.userId(),
                status,
                sourceType,
                q,
                pageable
        ).map(DocumentResponse::create);

        return ResponseEntity.ok(PageResponse.createPageResponse(search));

    }

    @GetMapping("/documents/{documentId}")
    public ResponseEntity<DocumentResponse> get(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("documentId") UUID docId
    ){

        var doc = documentService.get(docId, user.userId());

        return ResponseEntity.ok(DocumentResponse.create(doc));

    }

    @GetMapping("/documents/{documentId}/download")
    public ResponseEntity<PreSignedUrl> download(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("documentId") UUID docId
    ){

        var doc = documentService.preSignedDownload(docId, user.userId());

        return ResponseEntity.ok(doc);

    }

    @GetMapping("/documents/{documentId}/content")
    public ResponseEntity<DocumentContentResponse> getContent(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("documentId") UUID docId,
            @RequestParam(defaultValue = "0") int offset,
            @RequestParam(defaultValue = "20000") int limit
    ){

        var doc = documentService.getContent(
                docId,
                user.userId(),
                offset,
                limit
        );

        return ResponseEntity.ok(doc);

    }

    @PostMapping("/documents/{documentId}/retry")
    public ResponseEntity<DocumentResponse> retry(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("documentId") UUID docId
    ){
        Document retried = documentService.retry(docId, user.userId());
        return ResponseEntity.ok(DocumentResponse.create(retried));
    }

    @DeleteMapping("/documents/{documentId}")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("documentId") UUID documentId
    ){
        documentService.delete(documentId, user.userId());
        return ResponseEntity.noContent().build();
    }
}
