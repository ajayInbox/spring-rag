package com.doc.spring_rag.ai.chat;

import com.doc.spring_rag.document.Document;
import com.doc.spring_rag.document.DocumentRepository;
import com.doc.spring_rag.workspace.Workspace;
import com.doc.spring_rag.workspace.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ChatService {

    private final ChatRepository chatRepository;
    private final WorkspaceService workspaceService;
    private final ChatDocumentRepository chatDocumentRepository;
    private final DocumentRepository documentRepository;

    @Transactional
    public Chat create(
            UUID workspaceId,
            UUID ownerId,
            CreateChatRequest request
    ){

        Workspace workspace = workspaceService.getWorkspace(workspaceId, ownerId);
        String title = (request.title() != null && !request.title().isBlank())
                ? request.title()
                : "New Chat";
        Chat chat = Chat.create(workspace, ownerId, title);

        Chat savedChat = chatRepository.save(chat);
        workspaceService.adjustChatCount(workspaceId, 1);

        if(request.documentIds() != null && !request.documentIds().isEmpty()){
            attach(savedChat, workspaceId, ownerId, request.documentIds());
        }
        return savedChat;
    }

    @Transactional(readOnly = true)
    public Chat getChat(UUID chatId, UUID ownerId){
        return chatRepository.findByIdAndWorkspace_OwnerIdAndDeletedAtIsNull(
                chatId,
                ownerId
        ).orElseThrow(() -> new RuntimeException("Chat not found"));
    }

    @Transactional(readOnly = true)
    public List<Chat> getChats(UUID workspaceId, UUID ownerId){
        workspaceService.getWorkspace(workspaceId, ownerId);
        return chatRepository.findAllByWorkspaceIdAndWorkspace_OwnerIdAndDeletedAtIsNullOrderByLastMessageAtDescCreatedAtDesc(
                workspaceId,
                ownerId
        );
    }

    @Transactional
    public Chat updateChat(UUID chatId, UUID ownerId, UpdateChatRequest request){
        Chat chat = getChat(chatId, ownerId);
        chat.setTitle(request.title());
        return chatRepository.save(chat);
    }

    @Transactional
    public void deleteChat(UUID chatId, UUID ownerId){
        Chat chat = getChat(chatId, ownerId);
        chat.softDelete();
        chatRepository.save(chat);
        workspaceService.adjustChatCount(chat.getWorkspace().getId(), -1);
    }

    private void attach(
            Chat chat,
            UUID workspaceId,
            UUID attachedBy,
            List<UUID> documentIds
    ){

        for(UUID documentId : documentIds){
            documentRepository.findByIdAndWorkspace_IdAndDeletedAtIsNull(
                    documentId, workspaceId
            ).orElseThrow(() -> new RuntimeException("Document does not belong to this workspace"));

            if(!chatDocumentRepository.existsById_ChatIdAndId_DocumentId(
                    chat.getId(), documentId
            )){
                ChatDocument chatDocument = ChatDocument.create(
                        chat.getId(),
                        documentId,
                        attachedBy
                );
                chatDocumentRepository.save(chatDocument);
            }
        }
    }

    @Transactional
    public void attachDocuments(
            UUID chatId,
            UUID ownerId,
            List<UUID> documentIds
    ){
        if (documentIds == null || documentIds.isEmpty()) {
            return;
        }
        Chat chat = getChat(chatId, ownerId);
        attach(chat, chat.getWorkspace().getId(), ownerId, documentIds);
    }

    @Transactional(readOnly = true)
    public List<Document> listDocuments(UUID chatId, UUID ownerId){
        getChat(chatId, ownerId);
        List<ChatDocument> allByIdChatId = chatDocumentRepository.findAllById_ChatId(chatId);
        List<UUID> uuids = allByIdChatId.stream().map(
                cd -> cd.getId().getDocumentId()
        ).toList();
        if (uuids.isEmpty()) {
            return List.of();
        }
        return documentRepository.findAllById(uuids).stream()
                .filter(d -> d.getDeletedAt() == null)
                .toList();
    }

    @Transactional
    public void detachDoc(
            UUID chatId,
            UUID ownerId,
            UUID documentId
    ){
        Chat chat = getChat(chatId, ownerId);
        chatDocumentRepository.deleteByChatIdAndDocumentId(chat.getId(), documentId);
    }
}
