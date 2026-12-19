package com.doc.spring_rag.workspace;

import com.doc.spring_rag.common.LogUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class WorkspaceService {

    private final WorkspaceRepository workspaceRepository;

    public Workspace createWorkspace(UUID ownerId, WorkspaceDtos.CreateWorkspaceRequest createWorkspaceRequest) {

        if(workspaceRepository.existsByOwnerAndName(ownerId, createWorkspaceRequest.name())){
            log.warn("Workspace creation rejected: duplicate name ownerId={} name={}",
                    ownerId, LogUtils.sanitize(createWorkspaceRequest.name()));
            throw new RuntimeException("Workspace already exists");
        }

        Workspace workspace = Workspace.create(
                ownerId,
                createWorkspaceRequest.name(),
                createWorkspaceRequest.description()
        );

        Workspace saved = workspaceRepository.save(workspace);
        log.info("Workspace created workspaceId={} ownerId={} name={}",
                saved.getId(), ownerId, LogUtils.sanitize(saved.getName()));
        return saved;
    }

    public List<Workspace> getWorkspaces(UUID ownerId) {
        List<Workspace> workspaces = workspaceRepository.findAllByOwnerIdAndDeletedAtIsNullOrderByCreatedAtDesc(ownerId);
        log.debug("Listed workspaces ownerId={} count={}", ownerId, workspaces.size());
        return workspaces;
    }

    public Workspace getWorkspace(UUID workspaceId, UUID ownerId) {
        return workspaceRepository.findByIdAndOwnerIdAndDeletedAtIsNull(workspaceId, ownerId)
                .orElseThrow(() -> {
                    log.warn("Workspace not found workspaceId={} ownerId={}", workspaceId, ownerId);
                    return new RuntimeException("Workspace not found");
                });
    }

    public Workspace updateWorkspace(UUID workspaceId, UUID ownerId, WorkspaceDtos.UpdateWorkspaceRequest updateWorkspaceRequest) {

        Workspace workspace = getWorkspace(workspaceId, ownerId);

        if(updateWorkspaceRequest.name() != null && !updateWorkspaceRequest.name().isEmpty()){
            if(workspaceRepository.existsByOwnerAndName(ownerId, updateWorkspaceRequest.name())){
                log.warn("Workspace update rejected: duplicate name workspaceId={} ownerId={} name={}",
                        workspaceId, ownerId, LogUtils.sanitize(updateWorkspaceRequest.name()));
                throw new RuntimeException("Workspace already exists");
            }
            workspace.setName(updateWorkspaceRequest.name());
        }

        if(updateWorkspaceRequest.description() != null && !updateWorkspaceRequest.description().isEmpty()){
            workspace.setDescription(updateWorkspaceRequest.description());
        }

        Workspace saved = workspaceRepository.save(workspace);
        log.info("Workspace updated workspaceId={} ownerId={} nameUpdated={} descriptionUpdated={}",
                workspaceId, ownerId,
                updateWorkspaceRequest.name() != null && !updateWorkspaceRequest.name().isEmpty(),
                updateWorkspaceRequest.description() != null && !updateWorkspaceRequest.description().isEmpty());
        return saved;
    }

    public void deleteWorkspace(UUID workspaceId, UUID ownerId) {
        Workspace workspace = getWorkspace(workspaceId, ownerId);
        workspace.softDelete();
        workspaceRepository.save(workspace);
        log.info("Workspace soft-deleted workspaceId={} ownerId={}", workspaceId, ownerId);
    }

    public void adjust(UUID workspaceId, int docDelta, long bytesDelta) {
        Workspace workspace = workspaceRepository.findById(workspaceId).orElseThrow(() -> {
            log.warn("Workspace quota adjustment failed: not found workspaceId={}", workspaceId);
            return new RuntimeException("Workspace not found");
        });
        workspace.setDocCount(Math.max(0, workspace.getDocCount() + docDelta));
        workspace.setByteUsed(Math.max(0, workspace.getByteUsed() + bytesDelta));
        workspaceRepository.save(workspace);
        log.debug("Workspace quota adjusted workspaceId={} docDelta={} bytesDelta={} docCount={} bytesUsed={}",
                workspaceId, docDelta, bytesDelta, workspace.getDocCount(), workspace.getByteUsed());
    }

    public void adjustChatCount(UUID workspaceId, int chatDelta) {
        Workspace workspace = workspaceRepository.findById(workspaceId).orElseThrow(() -> {
            log.warn("Workspace chat count adjustment failed: not found workspaceId={}", workspaceId);
            return new RuntimeException("Workspace not found");
        });
        workspace.setChatCount(Math.max(0, workspace.getChatCount() + chatDelta));
        workspaceRepository.save(workspace);
        log.debug("Workspace chat count adjusted workspaceId={} chatDelta={} chatCount={}",
                workspaceId, chatDelta, workspace.getChatCount());
    }
}
