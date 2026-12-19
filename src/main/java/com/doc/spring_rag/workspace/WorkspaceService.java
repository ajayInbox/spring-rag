package com.doc.spring_rag.workspace;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WorkspaceService {

    private final WorkspaceRepository workspaceRepository;

    public Workspace createWorkspace(UUID ownerId, WorkspaceDtos.CreateWorkspaceRequest createWorkspaceRequest) {

        if(workspaceRepository.existsByOwnerAndName(ownerId, createWorkspaceRequest.name())){
            throw new RuntimeException("Workspace already exists");
        }

        Workspace workspace = Workspace.create(
                ownerId,
                createWorkspaceRequest.name(),
                createWorkspaceRequest.description()
        );

        return workspaceRepository.save(workspace);
    }

    public List<Workspace> getWorkspaces(UUID ownerId) {
        return workspaceRepository.findAllByOwnerIdAndDeletedAtIsNullOrderByCreatedAtDesc(ownerId);
    }

    public Workspace getWorkspace(UUID workspaceId, UUID ownerId) {
        return workspaceRepository.findByIdAndOwnerIdAndDeletedAtIsNull(workspaceId, ownerId)
                .orElseThrow(() -> new RuntimeException("Workspace not found"));
    }

    public Workspace updateWorkspace(UUID workspaceId, UUID ownerId, WorkspaceDtos.UpdateWorkspaceRequest updateWorkspaceRequest) {

        Workspace workspace = getWorkspace(workspaceId, ownerId);

        if(updateWorkspaceRequest.name() != null && !updateWorkspaceRequest.name().isEmpty()){
            if(workspaceRepository.existsByOwnerAndName(ownerId, updateWorkspaceRequest.name())){
                throw new RuntimeException("Workspace already exists");
            }
            workspace.setName(updateWorkspaceRequest.name());
        }

        if(updateWorkspaceRequest.description() != null && !updateWorkspaceRequest.description().isEmpty()){
            workspace.setDescription(updateWorkspaceRequest.description());
        }

        return workspaceRepository.save(workspace);
    }

    public void deleteWorkspace(UUID workspaceId, UUID ownerId) {
        Workspace workspace = getWorkspace(workspaceId, ownerId);
        workspace.softDelete();
        workspaceRepository.save(workspace);
    }

    public void adjust(UUID workspaceId, int docDelta, long bytesDelta) {
        Workspace workspace = workspaceRepository.findById(workspaceId).orElseThrow(() -> new RuntimeException("Workspace not found"));
        workspace.setDocCount(Math.max(0, workspace.getDocCount() + docDelta));
        workspace.setByteUsed(Math.max(0, workspace.getByteUsed() + bytesDelta));
        workspaceRepository.save(workspace);
    }

    public void adjustChatCount(UUID workspaceId, int chatDelta) {
        Workspace workspace = workspaceRepository.findById(workspaceId).orElseThrow(() -> new RuntimeException("Workspace not found"));
        workspace.setChatCount(Math.max(0, workspace.getChatCount() + chatDelta));
        workspaceRepository.save(workspace);
    }
}
