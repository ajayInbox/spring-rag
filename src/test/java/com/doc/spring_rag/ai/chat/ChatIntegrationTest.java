package com.doc.spring_rag.ai.chat;

import com.doc.spring_rag.ai.chunk.DocumentChunkRepository;
import com.doc.spring_rag.document.Document;
import com.doc.spring_rag.document.DocumentRepository;
import com.doc.spring_rag.document.SourceType;
import com.doc.spring_rag.message.MessageRepository;
import com.doc.spring_rag.security.RateLimitFilter;
import com.doc.spring_rag.security.RefreshTokenRepository;
import com.doc.spring_rag.security.RequestIdFilter;
import com.doc.spring_rag.user.UserRepository;
import com.doc.spring_rag.workspace.Workspace;
import com.doc.spring_rag.workspace.WorkspaceRepository;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class ChatIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    private RateLimitFilter rateLimitFilter;

    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ChatDocumentRepository chatDocumentRepository;

    @Autowired
    private MessageRepository messageRepository;

    @Autowired
    private ChatRepository chatRepository;

    @Autowired
    private DocumentChunkRepository documentChunkRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private WorkspaceRepository workspaceRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private UserRepository userRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .addFilters(requestIdFilter, rateLimitFilter, springSecurityFilterChain)
                .build();
        chatDocumentRepository.deleteAll();
        messageRepository.deleteAll();
        chatRepository.deleteAll();
        documentChunkRepository.deleteAll();
        documentRepository.deleteAll();
        workspaceRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
    }

    private record AuthInfo(String token, UUID userId) {}

    private AuthInfo registerAndGetAuth(String email, String ip) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .header("X-Forwarded-For", ip)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "password123",
                                  "fullName": "Chat Test User"
                                }
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andReturn();
        var tree = objectMapper.readTree(result.getResponse().getContentAsString());
        return new AuthInfo(
                tree.get("accessToken").asText(),
                UUID.fromString(tree.get("user").get("id").asText())
        );
    }

    private UUID createWorkspace(String token, String ip, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/workspace")
                        .header("X-Forwarded-For", ip)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "description": "Chat workspace"
                                }
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private Document createDocument(UUID workspaceId, UUID ownerId, String name) {
        Workspace ws = workspaceRepository.findById(workspaceId).orElseThrow();
        return documentRepository.save(Document.create(
                ws,
                ownerId,
                name,
                name,
                SourceType.PDF,
                "application/pdf",
                512L,
                UUID.randomUUID().toString(),
                "bucket",
                "w/" + workspaceId + "/d/" + UUID.randomUUID() + "/original/" + name
        ));
    }

    @Test
    void chatCrudAndDocumentAttachmentEndpointsWorkEndToEnd() throws Exception {
        AuthInfo owner = registerAndGetAuth("chat-owner@example.com", "10.3.0.1");
        UUID workspaceId = createWorkspace(owner.token(), "10.3.0.1", "Chat WS");
        UUID otherWorkspaceId = createWorkspace(owner.token(), "10.3.0.1", "Other Chat WS");

        Document doc1 = createDocument(workspaceId, owner.userId(), "doc1.pdf");
        Document doc2 = createDocument(workspaceId, owner.userId(), "doc2.pdf");
        Document otherWsDoc = createDocument(otherWorkspaceId, owner.userId(), "other.pdf");

        // 1. Unauthenticated request rejected
        mockMvc.perform(post("/api/v1/workspace/{wId}/chats", workspaceId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "title": "First Chat" }
                                """))
                .andExpect(status().isUnauthorized());

        // 2. Create chat without documentIds
        MvcResult createResult = mockMvc.perform(post("/api/v1/workspace/{wId}/chats", workspaceId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "title": "First Chat" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.title").value("First Chat"))
                .andExpect(jsonPath("$.messageCount").value(0))
                .andExpect(jsonPath("$.lastMessageAt").isNotEmpty())
                .andReturn();
        String chatId = objectMapper.readTree(createResult.getResponse().getContentAsString()).get("id").asText();

        // 3. Create chat with null/blank title and initial documentIds
        MvcResult createWithDocsResult = mockMvc.perform(post("/api/v1/workspace/{wId}/chats", workspaceId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "   ",
                                  "documentIds": ["%s"]
                                }
                                """.formatted(doc1.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("New Chat"))
                .andReturn();
        String secondChatId = objectMapper.readTree(createWithDocsResult.getResponse().getContentAsString()).get("id").asText();

        assertEquals(2, workspaceRepository.findById(workspaceId).orElseThrow().getChatCount());

        mockMvc.perform(get("/api/v1/chats/{chatId}/documents", secondChatId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].documentId").value(doc1.getId().toString()));

        // 4. List chats in workspace
        mockMvc.perform(get("/api/v1/workspace/{wId}/chats", workspaceId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        // 5. Get single chat
        mockMvc.perform(get("/api/v1/chats/{chatId}", chatId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(chatId))
                .andExpect(jsonPath("$.title").value("First Chat"));

        // 6. Update chat title (validation + success)
        mockMvc.perform(put("/api/v1/chats/{chatId}", chatId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "title": "   " }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(put("/api/v1/chats/{chatId}", chatId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "title": "Renamed Chat" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Renamed Chat"));

        // 7. Attach documents (validation, cross-workspace rejection, idempotent attach, list, detach)
        mockMvc.perform(post("/api/v1/chats/{chatId}/documents", chatId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "documentIds": [] }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(post("/api/v1/chats/{chatId}/documents", chatId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "documentIds": ["%s"] }
                                """.formatted(otherWsDoc.getId())))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/chats/{chatId}/documents", chatId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "documentIds": ["%s", "%s"] }
                                """.formatted(doc1.getId(), doc2.getId())))
                .andExpect(status().isNoContent());

        // Re-attaching doc1 is idempotent
        mockMvc.perform(post("/api/v1/chats/{chatId}/documents", chatId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "documentIds": ["%s"] }
                                """.formatted(doc1.getId())))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/chats/{chatId}/documents", chatId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        mockMvc.perform(delete("/api/v1/chats/{chatId}/documents/{docId}", chatId, doc1.getId())
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/chats/{chatId}/documents", chatId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].documentId").value(doc2.getId().toString()));

        // 8. Another user cannot access or mutate owner's chat
        AuthInfo otherUser = registerAndGetAuth("chat-other@example.com", "10.3.0.2");
        mockMvc.perform(get("/api/v1/chats/{chatId}", chatId)
                        .header("X-Forwarded-For", "10.3.0.2")
                        .header("Authorization", "Bearer " + otherUser.token()))
                .andExpect(status().isConflict());

        // 9. Delete chat soft-deletes it and decrements workspace chatCount
        mockMvc.perform(delete("/api/v1/chats/{chatId}", chatId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isNoContent());

        assertEquals(1, workspaceRepository.findById(workspaceId).orElseThrow().getChatCount());

        mockMvc.perform(get("/api/v1/chats/{chatId}", chatId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/v1/workspace/{wId}/chats", workspaceId)
                        .header("X-Forwarded-For", "10.3.0.1")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(secondChatId));
    }
}
