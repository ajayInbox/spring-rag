package com.doc.spring_rag.message;

import com.doc.spring_rag.ai.chat.AnswerGenerator;
import com.doc.spring_rag.ai.chat.ChatDocumentRepository;
import com.doc.spring_rag.ai.chat.ChatRepository;
import com.doc.spring_rag.ai.chunk.Chunk;
import com.doc.spring_rag.ai.chunk.DocumentChunk;
import com.doc.spring_rag.ai.chunk.DocumentChunkRepository;
import com.doc.spring_rag.ai.context.PromptContext;
import com.doc.spring_rag.ai.embed.ChunkEmbeddingService;
import com.doc.spring_rag.document.Document;
import com.doc.spring_rag.document.DocumentRepository;
import com.doc.spring_rag.document.SourceType;
import com.doc.spring_rag.security.RateLimitFilter;
import com.doc.spring_rag.security.RefreshTokenRepository;
import com.doc.spring_rag.security.RequestIdFilter;
import com.doc.spring_rag.user.UserRepository;
import com.doc.spring_rag.workspace.Workspace;
import com.doc.spring_rag.workspace.WorkspaceRepository;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class MessageIntegrationTest {

    private static final int DIMENSIONS = 1536;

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
    private ChunkEmbeddingService chunkEmbeddingService;

    @Autowired
    private MessageRepository messageRepository;

    @Autowired
    private ChatDocumentRepository chatDocumentRepository;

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

    @MockitoBean
    private EmbeddingModel embeddingModel;

    @MockitoBean
    private AnswerGenerator answerGenerator;

    private MockMvc mockMvc;
    private final List<UUID> createdDocumentIds = new ArrayList<>();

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

        when(embeddingModel.dimensions()).thenReturn(DIMENSIONS);
        when(embeddingModel.embed(anyString())).thenAnswer(inv -> vectorFor(inv.getArgument(0)));
        when(embeddingModel.embed(any(org.springframework.ai.document.Document.class))).thenAnswer(inv -> {
            org.springframework.ai.document.Document doc = inv.getArgument(0);
            return vectorFor(doc.getText());
        });
        when(embeddingModel.embed(anyList(), any(), any())).thenAnswer(inv -> {
            List<org.springframework.ai.document.Document> docs = inv.getArgument(0);
            return docs.stream().map(d -> vectorFor(d.getText())).toList();
        });
    }

    @AfterEach
    void cleanUpVectors() {
        for (UUID docId : createdDocumentIds) {
            chunkEmbeddingService.deleteDocumentEmbedding(docId);
        }
        createdDocumentIds.clear();
    }

    private static float[] vectorFor(String text) {
        float[] vec = new float[DIMENSIONS];
        String lower = text == null ? "" : text.toLowerCase();
        vec[0] = lower.contains("spring") ? 0.9f : 0.1f;
        vec[1] = lower.contains("postgres") ? 0.9f : 0.1f;
        vec[2] = 0.1f;
        return vec;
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
                                  "fullName": "Message Test User"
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
                                  "description": "Message workspace"
                                }
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private UUID createChat(String token, String ip, UUID workspaceId, String title) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/workspace/{wId}/chats", workspaceId)
                        .header("X-Forwarded-For", ip)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "title": "%s" }
                                """.formatted(title)))
                .andExpect(status().isOk())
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
    void messagesEndToEndCoversGroundingCitationsHistoryOrderFailureAndPagination() throws Exception {
        AuthInfo owner = registerAndGetAuth("msg-owner@example.com", "10.4.0.1");
        UUID workspaceId = createWorkspace(owner.token(), "10.4.0.1", "Message WS");
        UUID otherWorkspaceId = createWorkspace(owner.token(), "10.4.0.1", "Other WS");
        UUID chatId = createChat(owner.token(), "10.4.0.1", workspaceId, "RAG Conversation");

        // 1. Unauthenticated requests rejected
        mockMvc.perform(post("/api/v1/chats/{chatId}/messages", chatId)
                        .header("X-Forwarded-For", "10.4.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "content": "hello" }
                                """))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/chats/{chatId}/messages", chatId)
                        .header("X-Forwarded-For", "10.4.0.1"))
                .andExpect(status().isUnauthorized());

        // 2. Blank content fails validation
        mockMvc.perform(post("/api/v1/chats/{chatId}/messages", chatId)
                        .header("X-Forwarded-For", "10.4.0.1")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "content": "   " }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // 3. Turn 1: No embedded chunks -> ungrounded reply, AnswerGenerator not called
        mockMvc.perform(post("/api/v1/chats/{chatId}/messages", chatId)
                        .header("X-Forwarded-For", "10.4.0.1")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "content": "What does the empty workspace say?" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(false))
                .andExpect(jsonPath("$.truncated").value(false))
                .andExpect(jsonPath("$.citations", hasSize(0)))
                .andExpect(jsonPath("$.user.role").value("USER"))
                .andExpect(jsonPath("$.user.seq").value(1))
                .andExpect(jsonPath("$.user.status").value("COMPLETED"))
                .andExpect(jsonPath("$.assistant.role").value("ASSISTANT"))
                .andExpect(jsonPath("$.assistant.seq").value(2))
                .andExpect(jsonPath("$.assistant.status").value("COMPLETED"));

        verifyNoInteractions(answerGenerator);

        // Seed chunks in two docs of workspaceId + one in otherWorkspaceId
        Document doc1 = createDocument(workspaceId, owner.userId(), "spring-guide.pdf");
        Document doc2 = createDocument(workspaceId, owner.userId(), "postgres-guide.pdf");
        Document otherWsDoc = createDocument(otherWorkspaceId, owner.userId(), "secret.pdf");
        createdDocumentIds.addAll(List.of(doc1.getId(), doc2.getId(), otherWsDoc.getId()));

        chunkEmbeddingService.embedDocument(doc1.getId(), workspaceId, List.of(
                DocumentChunk.from(doc1.getId(), new Chunk(0, "Spring AI supports RAG pipelines", 6, 0, 32, 1))
        ));
        chunkEmbeddingService.embedDocument(doc2.getId(), workspaceId, List.of(
                DocumentChunk.from(doc2.getId(), new Chunk(0, "Postgres pgvector stores vectors", 5, 0, 32, 2))
        ));
        chunkEmbeddingService.embedDocument(otherWsDoc.getId(), otherWorkspaceId, List.of(
                DocumentChunk.from(otherWsDoc.getId(), new Chunk(0, "Spring secret in other workspace", 6, 0, 32, 1))
        ));

        // Attach only doc1 to chat so retrieval is scoped to doc1
        mockMvc.perform(post("/api/v1/chats/{chatId}/documents", chatId)
                        .header("X-Forwarded-For", "10.4.0.1")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "documentIds": ["%s"] }
                                """.formatted(doc1.getId())))
                .andExpect(status().isNoContent());

        // 4. Turn 2: Grounded answer with citation scoped strictly to attached doc1
        when(answerGenerator.generate(anyString(), any(PromptContext.class), anyList()))
                .thenReturn("Spring AI supports RAG pipelines [1].");

        mockMvc.perform(post("/api/v1/chats/{chatId}/messages", chatId)
                        .header("X-Forwarded-For", "10.4.0.1")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "content": "Tell me about spring RAG" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(true))
                .andExpect(jsonPath("$.truncated").value(false))
                .andExpect(jsonPath("$.citations", hasSize(1)))
                .andExpect(jsonPath("$.citations[0].marker").value(1))
                .andExpect(jsonPath("$.citations[0].documentId").value(doc1.getId().toString()))
                .andExpect(jsonPath("$.citations[0].pageNumber").value(1))
                .andExpect(jsonPath("$.user.seq").value(3))
                .andExpect(jsonPath("$.assistant.seq").value(4))
                .andExpect(jsonPath("$.assistant.content").value("Spring AI supports RAG pipelines [1]."));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<org.springframework.ai.chat.messages.Message>> historyCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(answerGenerator).generate(anyString(), any(PromptContext.class), historyCaptor.capture());
        List<org.springframework.ai.chat.messages.Message> turn2History = historyCaptor.getValue();
        assertEquals(2, turn2History.size());
        assertEquals("What does the empty workspace say?", turn2History.get(0).getText());
        assertTrue(turn2History.get(1).getText().contains("couldn't find anything"));

        // 5. Turn 3: History remains oldest-first (seq 1, 2, 3, 4)
        reset(answerGenerator);
        when(answerGenerator.generate(anyString(), any(PromptContext.class), anyList()))
                .thenReturn("Follow-up answer [1].");

        mockMvc.perform(post("/api/v1/chats/{chatId}/messages", chatId)
                        .header("X-Forwarded-For", "10.4.0.1")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "content": "Follow up on spring" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.seq").value(5))
                .andExpect(jsonPath("$.assistant.seq").value(6));

        verify(answerGenerator).generate(anyString(), any(PromptContext.class), historyCaptor.capture());
        List<org.springframework.ai.chat.messages.Message> turn3History = historyCaptor.getValue();
        assertEquals(4, turn3History.size());
        assertEquals("What does the empty workspace say?", turn3History.get(0).getText());
        assertEquals("Tell me about spring RAG", turn3History.get(2).getText());
        assertEquals("Spring AI supports RAG pipelines [1].", turn3History.get(3).getText());

        // 6. Turn 4: Generator failure persists FAILED assistant message cleanly
        reset(answerGenerator);
        when(answerGenerator.generate(anyString(), any(PromptContext.class), anyList()))
                .thenThrow(new RuntimeException("Upstream LLM unavailable"));

        mockMvc.perform(post("/api/v1/chats/{chatId}/messages", chatId)
                        .header("X-Forwarded-For", "10.4.0.1")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "content": "Trigger failure" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(false))
                .andExpect(jsonPath("$.citations", hasSize(0)))
                .andExpect(jsonPath("$.user.seq").value(7))
                .andExpect(jsonPath("$.assistant.seq").value(8))
                .andExpect(jsonPath("$.assistant.status").value("FAILED"))
                .andExpect(jsonPath("$.assistant.content").value("Something went wrong, please try again"));

        assertEquals(8, chatRepository.findById(chatId).orElseThrow().getMessageCount());

        // 7. Cursor pagination (newest-first)
        MvcResult page1Result = mockMvc.perform(get("/api/v1/chats/{chatId}/messages", chatId)
                        .param("limit", "3")
                        .header("X-Forwarded-For", "10.4.0.1")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].seq").value(8))
                .andExpect(jsonPath("$.items[1].seq").value(7))
                .andExpect(jsonPath("$.items[2].seq").value(6))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.nextCursor").value(6))
                .andReturn();

        long cursor1 = objectMapper.readTree(page1Result.getResponse().getContentAsString()).get("nextCursor").asLong();

        mockMvc.perform(get("/api/v1/chats/{chatId}/messages", chatId)
                        .param("beforeSeq", String.valueOf(cursor1))
                        .param("limit", "3")
                        .header("X-Forwarded-For", "10.4.0.1")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].seq").value(5))
                .andExpect(jsonPath("$.items[2].seq").value(3))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.nextCursor").value(3));

        mockMvc.perform(get("/api/v1/chats/{chatId}/messages", chatId)
                        .param("beforeSeq", "3")
                        .param("limit", "3")
                        .header("X-Forwarded-For", "10.4.0.1")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].seq").value(2))
                .andExpect(jsonPath("$.items[1].seq").value(1))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.nextCursor").value(1));

        // 8. Another user cannot post or list messages
        AuthInfo otherUser = registerAndGetAuth("msg-other@example.com", "10.4.0.2");
        mockMvc.perform(get("/api/v1/chats/{chatId}/messages", chatId)
                        .header("X-Forwarded-For", "10.4.0.2")
                        .header("Authorization", "Bearer " + otherUser.token()))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/chats/{chatId}/messages", chatId)
                        .header("X-Forwarded-For", "10.4.0.2")
                        .header("Authorization", "Bearer " + otherUser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "content": "unauthorized" }
                                """))
                .andExpect(status().isConflict());

        // 9. Deleting a chat with messages succeeds (soft delete) and blocks further access
        mockMvc.perform(delete("/api/v1/chats/{chatId}", chatId)
                        .header("X-Forwarded-For", "10.4.0.1")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/chats/{chatId}/messages", chatId)
                        .header("X-Forwarded-For", "10.4.0.1")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isConflict());

        assertFalse(messageRepository.findAllByChat_IdOrderBySequenceDesc(
                chatId, org.springframework.data.domain.PageRequest.of(0, 10)).isEmpty());
    }
}
