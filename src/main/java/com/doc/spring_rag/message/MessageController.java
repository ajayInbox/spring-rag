package com.doc.spring_rag.message;

import com.doc.spring_rag.ai.chat.ChatTurnService;
import com.doc.spring_rag.ai.chat.Turn;
import com.doc.spring_rag.security.AuthenticatedUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class MessageController {

    private final ChatTurnService chatTurnService;
    private final MessageService messageService;

    @PostMapping("/chats/{chatId}/messages")
    public ResponseEntity<ChatTurnResponse> create(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("chatId") UUID chatId,
            @Valid @RequestBody CreateMessageRequest request
            ){

        Turn asked = chatTurnService.ask(
                chatId, user.userId(), request.content()
        );

        ChatTurnResponse response = new ChatTurnResponse(
                MessageResponse.of(asked.userMsg()),
                MessageResponse.of(asked.assistantMsg()),
                asked.answer().citations(),
                asked.answer().grounded(),
                asked.answer().truncated()
        );
        return ResponseEntity.ok(response);
    }

    @GetMapping("/chats/{chatId}/messages")
    public ResponseEntity<CursorPage<MessageResponse>> list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("chatId") UUID chatId,
            @RequestParam(required = false) Long beforeSeq,
            @RequestParam(defaultValue = "50") int limit
    ){

        CursorPage<Message> page = messageService.list(
                chatId,
                user.userId(),
                beforeSeq,
                limit
        );

        var items = page.items()
                .stream()
                .map(MessageResponse::of)
                .toList();

        return ResponseEntity.ok(new CursorPage<>(
                items,
                page.nextCursor(),
                page.hasMore()
        ));
    }
}
