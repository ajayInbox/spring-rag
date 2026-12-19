package com.doc.spring_rag.ai.chat;

import com.doc.spring_rag.common.SoftDeletableEntity;
import com.doc.spring_rag.workspace.Workspace;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chats")
@Getter
@Setter
@NoArgsConstructor
public class Chat extends SoftDeletableEntity {

    @ManyToOne
    @JoinColumn(nullable = false)
    private Workspace workspace;

    @Column(nullable = false)
    private UUID createdBy;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private int messageCount=0;

    @Column(nullable = false)
    private Instant lastMessageAt;

    public static Chat create(Workspace workspace, UUID createdBy, String title) {
        Chat chat = new Chat();
        chat.setWorkspace(workspace);
        chat.setCreatedBy(createdBy);
        chat.setTitle(title);
        chat.setMessageCount(0);
        chat.setLastMessageAt(Instant.now());
        return chat;
    }
}
