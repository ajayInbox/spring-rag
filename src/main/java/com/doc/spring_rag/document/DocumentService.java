package com.doc.spring_rag.document;

import com.doc.spring_rag.common.LogUtils;
import com.doc.spring_rag.config.StorageProperties;
import com.doc.spring_rag.document.ingestion.DocumentIngestionService;
import com.doc.spring_rag.document.ingestion.DocumentIngestionStep;
import com.doc.spring_rag.document.ingestion.DocumentValidator;
import com.doc.spring_rag.document.storage.B2StorageService;
import com.doc.spring_rag.document.storage.PreSignedUrl;
import com.doc.spring_rag.document.storage.StorageKeyFactory;
import com.doc.spring_rag.workspace.Workspace;
import com.doc.spring_rag.workspace.WorkspaceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import javax.print.Doc;
import java.io.IOException;
import java.time.Duration;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentService {

    private static final Duration DURATION = Duration.ofMinutes(5);
    private final WorkspaceService  workspaceService;
    private final DocumentValidator documentValidator;
    private final LimitProperties limitProperties;
    private final DocumentRepository documentRepository;
    private final StorageProperties  storageProperties;
    private final StorageKeyFactory storageKeyFactory;
    private final B2StorageService b2StorageService;
    private final DocumentIngestionStep documentIngestionStep;
    private final DocumentIngestionService documentIngestionService;

    public Document upload(UUID workspaceId,
                           MultipartFile file,
                           String displayNameOverride,
                           UUID ownerId) {
        long startNanos = System.nanoTime();
        String safeFileName = LogUtils.sanitize(file.getOriginalFilename());
        log.info("Document upload started workspaceId={} ownerId={} fileName={} sizeBytes={}",
                workspaceId, ownerId, safeFileName, file.getSize());

        Workspace workspace = workspaceService.getWorkspace(workspaceId, ownerId);
        DocumentValidator.ValidatedUpload validatedUpload = documentValidator.validate(file);
        assertWithinQouta(workspace, validatedUpload.sizeBytes());
        Document existingDoc = documentRepository.findByWorkspace_IdAndCheckSumSha256AndDeletedAtIsNull(
                workspaceId, validatedUpload.checkSumSha256()
        ).orElse(null);
        if(existingDoc != null){
            log.info("Document upload deduplicated workspaceId={} existingDocumentId={} sha256Prefix={}",
                    workspaceId, existingDoc.getId(), LogUtils.shortHash(validatedUpload.checkSumSha256()));
            return existingDoc;
        }

        String displayName = displayNameOverride!=null && !displayNameOverride.isBlank() ? displayNameOverride : file.getOriginalFilename();

        Document newDoc = Document.create(
                workspace,
                ownerId,
                displayName,
                file.getOriginalFilename(),
                validatedUpload.sourceType(),
                validatedUpload.mimeType(),
                validatedUpload.sizeBytes(),
                validatedUpload.checkSumSha256(),
                storageProperties.bucket(),
                "storage-key"
        );

        Document saved = documentRepository.save(newDoc);
        String storageKey = storageKeyFactory.originalKey(workspaceId, saved.getId(), file.getOriginalFilename());
        saved.setStorageKey(storageKey);

        String contentType = file.getContentType()!=null ? file.getContentType() : validatedUpload.mimeType();

        try {
            b2StorageService.put(
                    storageKey,
                    file.getInputStream(),
                    file.getSize(),
                    contentType
            );
        } catch (IOException e) {
            log.error("Document upload failed during storage put documentId={} workspaceId={} storageKey={}",
                    saved.getId(), workspaceId, storageKey, e);
            saved.markFailed("DOCUMENT_UPLOAD_FAILED", "Document upload failed, Please try again later");
            documentRepository.save(saved);
            throw new RuntimeException(e);
        }

        saved.setStatus(DocumentStatus.UPLOADED);
        documentRepository.save(saved);

        workspaceService.adjust(
                workspaceId,
                1,
                validatedUpload.sizeBytes()
        );

        // extract text from uploaded pdf
        //create chunk from extracted text
        // create embedding from chunks
        ingestAfterCommit(
                saved.getId(),
                workspaceId
        );

        log.info("Document uploaded documentId={} workspaceId={} sizeBytes={} storageKey={} sha256Prefix={} durationMs={}",
                saved.getId(), workspaceId, validatedUpload.sizeBytes(), storageKey,
                LogUtils.shortHash(validatedUpload.checkSumSha256()), LogUtils.elapsedMs(startNanos));

        return saved;

    }

    public PreSignedUrl preSignedDownload(UUID documentId, UUID ownerId) {
        Document doc = get(documentId, ownerId);
        PreSignedUrl url = b2StorageService.presignUrl(doc.getStorageKey(), DURATION);
        log.info("Generated pre-signed download URL documentId={} workspaceId={} ownerId={} ttlSeconds={}",
                documentId, doc.getWorkspace().getId(), ownerId, DURATION.toSeconds());
        return url;
    }

    public Document get(UUID documentId, UUID ownerId) {
        return documentRepository.findByIdAndWorkspace_OwnerIdAndDeletedAtIsNull(
                documentId,
                ownerId
        ).orElseThrow(() -> {
            log.warn("Document not found documentId={} ownerId={}", documentId, ownerId);
            return new RuntimeException("Document not found");
        });
    }

    public Page<Document> search(UUID workspaceId,
                                 UUID ownerId,
                                 DocumentStatus documentStatus,
                                 SourceType sourceType,
                                 String q,
                                 Pageable pageable) {

        workspaceService.getWorkspace(workspaceId, ownerId);
        String normalizedQ = q==null?"":q;
        Page<Document> page = documentRepository.search(
                workspaceId,
                documentStatus,
                sourceType,
                normalizedQ,
                pageable
        );
        log.debug("Document search workspaceId={} status={} sourceType={} hasQuery={} page={} size={} totalElements={}",
                workspaceId, documentStatus, sourceType, !normalizedQ.isBlank(),
                pageable.getPageNumber(), pageable.getPageSize(), page.getTotalElements());
        return page;
    }

    public DocumentContentResponse getContent(
            UUID documentId,
            UUID ownerId,
            int offset,
            int limit
    ){
        Document document = get(documentId, ownerId);
        if(document.getStatus()!=DocumentStatus.READY || document.getExtractedKey()==null){
            log.warn("Document content requested before ready documentId={} status={} hasExtractedKey={}",
                    documentId, document.getStatus(), document.getExtractedKey() != null);
            throw new RuntimeException("Document has not finished yet");
        }

        String asString = b2StorageService.getAsString(document.getExtractedKey());
        int from = Math.clamp(offset, 0, asString.length());
        int to = Math.min(from+Math.max(0, limit),  asString.length());

        String content = asString.substring(from, to);
        log.debug("Read extracted document content documentId={} offset={} returnedLength={} totalLength={}",
                documentId, from, to - from, asString.length());

        return new DocumentContentResponse(
                content,
                from,
                to-from,
                asString.length()
        );
    }

    public Document retry(UUID documentId, UUID ownerId) {
        Document document = get(documentId, ownerId);
        if(document.getStatus()!=DocumentStatus.FAILED){
            log.warn("Document retry rejected: status is not FAILED documentId={} status={}",
                    documentId, document.getStatus());
            throw new RuntimeException("Only Failed Document will be retried");
        }
        String previousErrorCode = document.getErrorCode();
        document.setStatus(DocumentStatus.UPLOADED);
        document.setErrorCode(null);
        document.setErrorMessage(null);
        documentRepository.save(document);
        log.info("Document reset for retry documentId={} workspaceId={} previousErrorCode={}",
                documentId, document.getWorkspace().getId(), previousErrorCode);

        // TODO ingestion process

        return document;
    }

    public void delete(UUID documentId, UUID ownerId) {
        Document document = get(documentId, ownerId);
        document.softDelete();
        documentRepository.save(document);

        // TODO delete chat related to this doc
        // TODO delete chunks related to this doc

        workspaceService.adjust(
                document.getWorkspace().getId(),
                -1,
                -document.getSizeBytes()
        );
        log.info("Document soft-deleted documentId={} workspaceId={} ownerId={} reclaimedBytes={}",
                documentId, document.getWorkspace().getId(), ownerId, document.getSizeBytes());
    }

    private void ingestAfterCommit(UUID documentId, UUID workspaceId) {
        if(!TransactionSynchronizationManager.isSynchronizationActive()){
            log.debug("No active transaction synchronization; triggering ingestion immediately documentId={} workspaceId={}",
                    documentId, workspaceId);
            documentIngestionService.ingestDocument(documentId, workspaceId);
            return;
        }
        log.debug("Registering afterCommit ingestion trigger documentId={} workspaceId={}", documentId, workspaceId);
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        log.debug("Transaction committed; dispatching async ingestion documentId={} workspaceId={}",
                                documentId, workspaceId);
                        documentIngestionService.ingestDocument(documentId, workspaceId);
                    }
                }
        );
    }

    private void assertWithinQouta(Workspace workspace, long aLong) {

        long limit = limitProperties.workspaceBytes();
        if(workspace.getByteUsed() + aLong > limit) {
            log.warn("Workspace storage quota exceeded workspaceId={} bytesUsed={} incomingBytes={} limitBytes={}",
                    workspace.getId(), workspace.getByteUsed(), aLong, limit);
            throw new IllegalArgumentException("Workspace has exceeded its limit.");
        }
    }

}
