package com.doc.spring_rag.ai.chat;

import com.doc.spring_rag.document.Document;
import com.doc.spring_rag.document.DocumentResponse;
import com.doc.spring_rag.security.AuthenticatedUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class ChatController {

    private final ChatService chatService;

    @PostMapping("/workspace/{wId}/chats")
    public ResponseEntity<ChatResponse> create(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("wId") UUID wId,
            @Valid @RequestBody CreateChatRequest createChatRequest
    ) {

        Chat chat = chatService.create(
                wId,
                user.userId(),
                createChatRequest
        );
        return ResponseEntity.ok(ChatResponse.from(chat));
    }

    @GetMapping("/workspace/{wId}/chats")
    public ResponseEntity<List<ChatResponse>> getChats(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("wId") UUID wId
    ) {
        List<Chat> chats = chatService.getChats(
                wId,
                user.userId()
        );
        return ResponseEntity.ok(chats.stream().map(
                ChatResponse::from
        ).toList());
    }

    @GetMapping("/chats/{chatId}")
    public ResponseEntity<ChatResponse> getChat(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("chatId") UUID chatId
    ) {
        Chat chat = chatService.getChat(
                chatId,
                user.userId()
        );
        return ResponseEntity.ok(ChatResponse.from(chat));
    }

    @DeleteMapping("/chats/{chatId}")
    public ResponseEntity<Void> deleteChat(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("chatId") UUID chatId
    ) {
        chatService.deleteChat(
                chatId,
                user.userId()
        );
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/chats/{chatId}")
    public ResponseEntity<ChatResponse> updateChat(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("chatId") UUID chatId,
            @Valid @RequestBody UpdateChatRequest updateChatRequest
    ) {
        Chat chat = chatService.updateChat(
                chatId,
                user.userId(),
                updateChatRequest
        );
        return ResponseEntity.ok(ChatResponse.from(chat));
    }

    @PostMapping("/chats/{chatId}/documents")
    public ResponseEntity<Void> attachDocument(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("chatId") UUID chatId,
            @Valid @RequestBody AttachDocumentRequest attachDocumentRequest
    ) {

        chatService.attachDocuments(
                chatId,
                user.userId(),
                attachDocumentRequest.documentIds()
        );
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/chats/{chatId}/documents")
    public ResponseEntity<List<DocumentResponse>> listAttachDocuments(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("chatId") UUID chatId
    ) {

        List<Document> documents = chatService.listDocuments(
                chatId,
                user.userId()
        );
        return ResponseEntity.ok(documents.stream()
                .map(DocumentResponse::create).toList());
    }

    @DeleteMapping("/chats/{chatId}/documents/{docId}")
    public ResponseEntity<Void> detachDocument(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("chatId") UUID chatId,
            @PathVariable("docId") UUID docId
    ) {

        chatService.detachDoc(
                chatId,
                user.userId(),
                docId
        );
        return ResponseEntity.noContent().build();
    }
}
