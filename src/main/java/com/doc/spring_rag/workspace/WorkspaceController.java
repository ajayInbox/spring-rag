package com.doc.spring_rag.workspace;

import com.doc.spring_rag.security.AuthenticatedUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workspace")
@RequiredArgsConstructor
public class WorkspaceController {

    private final WorkspaceService workspaceService;

    @PostMapping
    public ResponseEntity<Workspace> create(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody WorkspaceDtos.CreateWorkspaceRequest createWorkspaceRequest) {

        return ResponseEntity.status(HttpStatus.CREATED).body(workspaceService.createWorkspace(
                user.userId(),
                createWorkspaceRequest
        ));

    }

    @GetMapping
    public ResponseEntity<List<WorkspaceDtos.WorkspaceResponse>> getAll(
            @AuthenticationPrincipal AuthenticatedUser user
    ){
        List<Workspace> workspaces = workspaceService.getWorkspaces(user.userId());

        List<WorkspaceDtos.WorkspaceResponse> workspaceResponses = workspaces.stream()
                .map(WorkspaceDtos.WorkspaceResponse::from)
                .toList();

        return ResponseEntity.status(HttpStatus.OK).body(workspaceResponses);
    }

    @GetMapping("/{workspaceId}")
    public ResponseEntity<WorkspaceDtos.WorkspaceResponse> get(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("workspaceId") UUID workspaceId
    ){
        Workspace workspace = workspaceService.getWorkspace(workspaceId, user.userId());
        return ResponseEntity.status(HttpStatus.OK).body(WorkspaceDtos.WorkspaceResponse.from(workspace));
    }

    @PutMapping("/{workspaceId}")
    public ResponseEntity<WorkspaceDtos.WorkspaceResponse> update(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("workspaceId") UUID workspaceId,
            @Valid @RequestBody WorkspaceDtos.UpdateWorkspaceRequest updateWorkspaceRequest
    ){
        Workspace workspace = workspaceService.updateWorkspace(
                workspaceId,
                user.userId(),
                updateWorkspaceRequest
        );

        return ResponseEntity.status(HttpStatus.OK).body(WorkspaceDtos.WorkspaceResponse.from(workspace));
    }

    @DeleteMapping("/{workspaceId}")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("workspaceId") UUID workspaceId
    ){
        workspaceService.deleteWorkspace(workspaceId, user.userId());
        return ResponseEntity.noContent().build();
    }


}
