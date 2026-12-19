package com.doc.spring_rag.ai.chat;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ChatDocumentRepository extends JpaRepository<ChatDocument, ChatDocumentId> {

    List<ChatDocument> findAllById_ChatId(UUID chatId);

    @Modifying
    @Query(
            """
delete from ChatDocument cd where cd.id.chatId = :chatId and cd.id.documentId = :documentId
"""
    )
    void deleteByChatIdAndDocumentId(@Param("chatId") UUID chatId, @Param("documentId") UUID documentId);

    @Modifying
    @Query(
            "delete from ChatDocument cd where cd.id.documentId = :documentId"
    )
    void deleteAllByDocumentId(@Param("documentId") UUID documentId);

    boolean existsById_ChatIdAndId_DocumentId(UUID chatId, UUID documentId);
}
