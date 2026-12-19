package com.doc.spring_rag.ai.chat;

import com.doc.spring_rag.document.Document;
import com.doc.spring_rag.document.DocumentRepository;
import com.doc.spring_rag.workspace.Workspace;
import com.doc.spring_rag.workspace.WorkspaceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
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

        int attachedCount = 0;
        if(request.documentIds() != null && !request.documentIds().isEmpty()){
            attachedCount = attach(savedChat, workspaceId, ownerId, request.documentIds());
        }
        log.info("Chat created chatId={} workspaceId={} ownerId={} attachedDocCount={}",
                savedChat.getId(), workspaceId, ownerId, attachedCount);
        return savedChat;
    }

    @Transactional(readOnly = true)
    public Chat getChat(UUID chatId, UUID ownerId){
        return chatRepository.findByIdAndWorkspace_OwnerIdAndDeletedAtIsNull(
                chatId,
                ownerId
        ).orElseThrow(() -> {
            log.warn("Chat not found chatId={} ownerId={}", chatId, ownerId);
            return new RuntimeException("Chat not found");
        });
    }

    @Transactional(readOnly = true)
    public List<Chat> getChats(UUID workspaceId, UUID ownerId){
        workspaceService.getWorkspace(workspaceId, ownerId);
        List<Chat> chats = chatRepository.findAllByWorkspaceIdAndWorkspace_OwnerIdAndDeletedAtIsNullOrderByLastMessageAtDescCreatedAtDesc(
                workspaceId,
                ownerId
        );
        log.debug("Listed chats workspaceId={} ownerId={} count={}", workspaceId, ownerId, chats.size());
        return chats;
    }

    @Transactional
    public Chat updateChat(UUID chatId, UUID ownerId, UpdateChatRequest request){
        Chat chat = getChat(chatId, ownerId);
        chat.setTitle(request.title());
        Chat saved = chatRepository.save(chat);
        log.info("Chat updated chatId={} ownerId={}", chatId, ownerId);
        return saved;
    }

    @Transactional
    public void deleteChat(UUID chatId, UUID ownerId){
        Chat chat = getChat(chatId, ownerId);
        chat.softDelete();
        chatRepository.save(chat);
        workspaceService.adjustChatCount(chat.getWorkspace().getId(), -1);
        log.info("Chat soft-deleted chatId={} workspaceId={} ownerId={}",
                chatId, chat.getWorkspace().getId(), ownerId);
    }

    private int attach(
            Chat chat,
            UUID workspaceId,
            UUID attachedBy,
            List<UUID> documentIds
    ){
        int newlyAttached = 0;
        for(UUID documentId : documentIds){
            documentRepository.findByIdAndWorkspace_IdAndDeletedAtIsNull(
                    documentId, workspaceId
            ).orElseThrow(() -> {
                log.warn("Attach failed: document not found in workspace chatId={} documentId={} workspaceId={}",
                        chat.getId(), documentId, workspaceId);
                return new RuntimeException("Document does not belong to this workspace");
            });

            if(!chatDocumentRepository.existsById_ChatIdAndId_DocumentId(
                    chat.getId(), documentId
            )){
                ChatDocument chatDocument = ChatDocument.create(
                        chat.getId(),
                        documentId,
                        attachedBy
                );
                chatDocumentRepository.save(chatDocument);
                newlyAttached++;
            }
        }
        return newlyAttached;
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
        int newlyAttached = attach(chat, chat.getWorkspace().getId(), ownerId, documentIds);
        log.info("Attached documents to chat chatId={} workspaceId={} requested={} newlyAttached={}",
                chatId, chat.getWorkspace().getId(), documentIds.size(), newlyAttached);
    }

    @Transactional(readOnly = true)
    public List<Document> listDocuments(UUID chatId, UUID ownerId){
        getChat(chatId, ownerId);
        List<ChatDocument> allByIdChatId = chatDocumentRepository.findAllById_ChatId(chatId);
        List<UUID> uuids = allByIdChatId.stream().map(
                cd -> cd.getId().getDocumentId()
        ).toList();
        if (uuids.isEmpty()) {
            log.debug("Listed attached chat documents chatId={} count=0", chatId);
            return List.of();
        }
        List<Document> docs = documentRepository.findAllById(uuids).stream()
                .filter(d -> d.getDeletedAt() == null)
                .toList();
        log.debug("Listed attached chat documents chatId={} count={}", chatId, docs.size());
        return docs;
    }

    @Transactional
    public void detachDoc(
            UUID chatId,
            UUID ownerId,
            UUID documentId
    ){
        Chat chat = getChat(chatId, ownerId);
        chatDocumentRepository.deleteByChatIdAndDocumentId(chat.getId(), documentId);
        log.info("Detached document from chat chatId={} documentId={} ownerId={}",
                chatId, documentId, ownerId);
    }
}
