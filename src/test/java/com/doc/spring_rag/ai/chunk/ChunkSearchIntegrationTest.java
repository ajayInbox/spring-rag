package com.doc.spring_rag.ai.chunk;

import com.doc.spring_rag.ai.chat.ChatDocumentRepository;
import com.doc.spring_rag.ai.chat.ChatRepository;
import com.doc.spring_rag.ai.embed.ChunkEmbeddingService;
import com.doc.spring_rag.document.DocumentRepository;
import com.doc.spring_rag.message.MessageRepository;
import com.doc.spring_rag.security.RateLimitFilter;
import com.doc.spring_rag.security.RefreshTokenRepository;
import com.doc.spring_rag.security.RequestIdFilter;
import com.doc.spring_rag.user.UserRepository;
import com.doc.spring_rag.workspace.WorkspaceRepository;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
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

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class ChunkSearchIntegrationTest {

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

    @MockitoBean
    private EmbeddingModel embeddingModel;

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
        when(embeddingModel.embed(any(Document.class))).thenAnswer(inv -> {
            Document doc = inv.getArgument(0);
            return vectorFor(doc.getText());
        });
        when(embeddingModel.embed(anyList(), any(), any())).thenAnswer(inv -> {
            List<Document> docs = inv.getArgument(0);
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

    private String registerAndGetToken(String email, String ip) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .header("X-Forwarded-For", ip)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "password123",
                                  "fullName": "Search Test User"
                                }
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private UUID createWorkspace(String token, String ip, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/workspace")
                        .header("X-Forwarded-For", ip)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "description": "Search workspace"
                                }
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    @Test
    void searchChunksSupportsWorkspaceScopeDocumentFilterValidationAndAuth() throws Exception {
        String ownerToken = registerAndGetToken("search-owner@example.com", "10.2.0.1");
        UUID workspaceId = createWorkspace(ownerToken, "10.2.0.1", "Search WS");
        UUID otherWorkspaceId = createWorkspace(ownerToken, "10.2.0.1", "Other WS");

        UUID doc1 = UUID.randomUUID();
        UUID doc2 = UUID.randomUUID();
        UUID otherWsDoc = UUID.randomUUID();
        createdDocumentIds.addAll(List.of(doc1, doc2, otherWsDoc));

        chunkEmbeddingService.embedDocument(doc1, workspaceId, List.of(
                DocumentChunk.from(doc1, new Chunk(0, "Spring AI vector retrieval guide", 6, 0, 32, 1)),
                DocumentChunk.from(doc1, new Chunk(1, "General introduction section", 4, 33, 61, 2))
        ));
        chunkEmbeddingService.embedDocument(doc2, workspaceId, List.of(
                DocumentChunk.from(doc2, new Chunk(0, "Postgres pgvector HNSW index tuning", 6, 0, 35, 1))
        ));
        chunkEmbeddingService.embedDocument(otherWsDoc, otherWorkspaceId, List.of(
                DocumentChunk.from(otherWsDoc, new Chunk(0, "Spring AI secret in another workspace", 7, 0, 37, 1))
        ));

        // 1. Unauthenticated request is rejected with 401
        mockMvc.perform(post("/api/v1/workspaces/{wId}/search", workspaceId)
                        .header("X-Forwarded-For", "10.2.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "query": "spring" }
                                """))
                .andExpect(status().isUnauthorized());

        // 2. Invalid requests fail validation with 400
        mockMvc.perform(post("/api/v1/workspaces/{wId}/search", workspaceId)
                        .header("X-Forwarded-For", "10.2.0.1")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "query": "   ", "topK": 5 }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(post("/api/v1/workspaces/{wId}/search", workspaceId)
                        .header("X-Forwarded-For", "10.2.0.1")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "query": "spring", "topK": 0 }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // 3. Workspace-wide search (omitting topK defaults to 5) returns only chunks from workspaceId
        mockMvc.perform(post("/api/v1/workspaces/{wId}/search", workspaceId)
                        .header("X-Forwarded-For", "10.2.0.1")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "query": "spring" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].documentId").value(doc1.toString()))
                .andExpect(jsonPath("$[0].content").value("Spring AI vector retrieval guide"))
                .andExpect(jsonPath("$[0].pageNumber").value(1))
                .andExpect(jsonPath("$[*].documentId", not(hasItem(otherWsDoc.toString()))));

        // 4. Filtering by documentIds restricts results to the specified document
        mockMvc.perform(post("/api/v1/workspaces/{wId}/search", workspaceId)
                        .header("X-Forwarded-For", "10.2.0.1")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "postgres",
                                  "documentIds": ["%s"],
                                  "topK": 5
                                }
                                """.formatted(doc2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].documentId").value(doc2.toString()))
                .andExpect(jsonPath("$[0].content").value("Postgres pgvector HNSW index tuning"));

        // 5. Another user cannot search this workspace
        String otherToken = registerAndGetToken("search-other@example.com", "10.2.0.2");
        mockMvc.perform(post("/api/v1/workspaces/{wId}/search", workspaceId)
                        .header("X-Forwarded-For", "10.2.0.2")
                        .header("Authorization", "Bearer " + otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "query": "spring", "topK": 3 }
                                """))
                .andExpect(status().isConflict());

        // 6. Test embedding endpoint (/api/v1/embedding)
        mockMvc.perform(get("/api/v1/embedding")
                        .param("text", "spring rag")
                        .header("X-Forwarded-For", "10.2.0.1")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(DIMENSIONS)));
    }
}
