package com.doc.spring_rag.ai.chat;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ChatRepository extends JpaRepository<Chat, UUID> {

    Optional<Chat> findByIdAndWorkspace_OwnerIdAndDeletedAtIsNull(UUID id, UUID ownerId);

    List<Chat> findAllByWorkspaceIdAndWorkspace_OwnerIdAndDeletedAtIsNullOrderByLastMessageAtDescCreatedAtDesc(
            UUID workspaceId, UUID ownerId);
}
