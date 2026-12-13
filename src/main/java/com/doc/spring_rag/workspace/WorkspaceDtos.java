package com.doc.spring_rag.workspace;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class WorkspaceDtos {

    private WorkspaceDtos() {
    }

    public record CreateWorkspaceRequest (
            @NotBlank
            @Size(min = 1, max = 100)
            String name,

            @NotBlank
            @Size(min = 1, max = 500)
            String description
    ){}

    public record UpdateWorkspaceRequest (
            @NotBlank
            @Size(min = 1, max = 100)
            String name,

            @NotBlank
            @Size(min = 1, max = 500)
            String description
    ){}

    public record WorkspaceResponse (

            UUID id,
            String name,
            String description,
            int docCount,
            int chatCount,
            long byteUsed,
            Instant createdAt,
            Instant updatedAt

    ){
        public static WorkspaceResponse from(Workspace workspace){
            return new WorkspaceResponse(
                    workspace.getId(),
                    workspace.getName(),
                    workspace.getDescription(),
                    workspace.getDocCount(),
                    workspace.getChatCount(),
                    workspace.getByteUsed(),
                    workspace.getCreatedAt(),
                    workspace.getUpdateAt()
            );
        }
    }


}
