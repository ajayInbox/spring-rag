package com.doc.spring_rag;

import com.doc.spring_rag.ai.chat.ChatDocumentRepository;
import com.doc.spring_rag.ai.chat.ChatRepository;
import com.doc.spring_rag.ai.chunk.DocumentChunkRepository;
import com.doc.spring_rag.document.storage.B2StorageService;
import com.doc.spring_rag.document.Document;
import com.doc.spring_rag.document.DocumentRepository;
import com.doc.spring_rag.document.DocumentStatus;
import com.doc.spring_rag.document.storage.PreSignedUrl;
import com.doc.spring_rag.message.MessageRepository;
import com.doc.spring_rag.security.RateLimitFilter;
import com.doc.spring_rag.security.RefreshTokenRepository;
import com.doc.spring_rag.security.RequestIdFilter;
import com.doc.spring_rag.user.UserRepository;
import com.doc.spring_rag.workspace.WorkspaceRepository;
import jakarta.servlet.Filter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class WorkspaceAndDocumentIntegrationTest {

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
    private ChatRepository chatRepository;

    @Autowired
    private MessageRepository messageRepository;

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
    private B2StorageService b2StorageService;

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

        doNothing().when(b2StorageService).put(anyString(), any(), anyLong(), anyString());
    }

    private String registerAndGetToken(String email, String ip) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .header("X-Forwarded-For", ip)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "password123",
                                  "fullName": "Test User"
                                }
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private byte[] createMinimalPdfBytes() throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            doc.addPage(new PDPage());
            doc.save(out);
            return out.toByteArray();
        }
    }

    @Test
    void workspaceCrudEndpointsWorkEndToEnd() throws Exception {
        String token = registerAndGetToken("ws-user@example.com", "10.1.0.1");

        MvcResult createResult = mockMvc.perform(post("/api/v1/workspace")
                        .header("X-Forwarded-For", "10.1.0.1")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Research",
                                  "description": "RAG workspace"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Research"))
                .andReturn();

        String workspaceId = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .get("id").asText();

        mockMvc.perform(get("/api/v1/workspace")
                        .header("X-Forwarded-For", "10.1.0.1")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(workspaceId));

        mockMvc.perform(get("/api/v1/workspace/{id}", workspaceId)
                        .header("X-Forwarded-For", "10.1.0.1")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Research"));

        mockMvc.perform(put("/api/v1/workspace/{id}", workspaceId)
                        .header("X-Forwarded-For", "10.1.0.1")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Research Updated",
                                  "description": "Updated description"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Research Updated"))
                .andExpect(jsonPath("$.description").value("Updated description"));

        mockMvc.perform(delete("/api/v1/workspace/{id}", workspaceId)
                        .header("X-Forwarded-For", "10.1.0.1")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/workspace")
                        .header("X-Forwarded-For", "10.1.0.1")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void documentEndpointsWorkEndToEnd() throws Exception {
        String token = registerAndGetToken("doc-user@example.com", "10.1.0.2");

        MvcResult wsResult = mockMvc.perform(post("/api/v1/workspace")
                        .header("X-Forwarded-For", "10.1.0.2")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Docs",
                                  "description": "Documents workspace"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String workspaceId = objectMapper.readTree(wsResult.getResponse().getContentAsString())
                .get("id").asText();

        MockMultipartFile pdfFile = new MockMultipartFile(
                "file",
                "sample.pdf",
                "application/pdf",
                createMinimalPdfBytes()
        );

        MvcResult uploadResult = mockMvc.perform(multipart("/api/v1/workspace/{wId}/documents/upload", workspaceId)
                        .file(pdfFile)
                        .param("displayName", "Sample Document")
                        .header("X-Forwarded-For", "10.1.0.2")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Sample Document"))
                .andExpect(jsonPath("$.status").value("UPLOADED"))
                .andReturn();

        UUID documentId = UUID.fromString(
                objectMapper.readTree(uploadResult.getResponse().getContentAsString()).get("documentId").asText()
        );

        mockMvc.perform(get("/api/v1/workspace/{wId}/documents", workspaceId)
                        .header("X-Forwarded-For", "10.1.0.2")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].documentId").value(documentId.toString()));

        mockMvc.perform(get("/api/v1/documents/{documentId}", documentId)
                        .header("X-Forwarded-For", "10.1.0.2")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentId").value(documentId.toString()));

        when(b2StorageService.presignUrl(anyString(), any(Duration.class)))
                .thenReturn(new PreSignedUrl("https://example.test/presigned", Instant.now().plusSeconds(300)));

        mockMvc.perform(get("/api/v1/documents/{documentId}/download", documentId)
                        .header("X-Forwarded-For", "10.1.0.2")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("https://example.test/presigned"));

        Document readyDoc = documentRepository.findById(documentId).orElseThrow();
        readyDoc.setStatus(DocumentStatus.READY);
        readyDoc.setExtractedKey("extracted/key.txt");
        documentRepository.save(readyDoc);
        when(b2StorageService.getAsString("extracted/key.txt")).thenReturn("Hello RAG World");

        mockMvc.perform(get("/api/v1/documents/{documentId}/content", documentId)
                        .param("offset", "0")
                        .param("limit", "5")
                        .header("X-Forwarded-For", "10.1.0.2")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("Hello"))
                .andExpect(jsonPath("$.offset").value(0))
                .andExpect(jsonPath("$.length").value(5))
                .andExpect(jsonPath("$.totalLength").value(15));

        String otherToken = registerAndGetToken("other-user@example.com", "10.1.0.3");
        mockMvc.perform(get("/api/v1/workspace/{wId}/documents", workspaceId)
                        .header("X-Forwarded-For", "10.1.0.3")
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isConflict());

        Document failedDoc = documentRepository.findById(documentId).orElseThrow();
        failedDoc.markFailed("ERR", "Parse failed");
        documentRepository.save(failedDoc);

        mockMvc.perform(post("/api/v1/documents/{documentId}/retry", documentId)
                        .header("X-Forwarded-For", "10.1.0.2")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UPLOADED"));

        mockMvc.perform(delete("/api/v1/documents/{documentId}", documentId)
                        .header("X-Forwarded-For", "10.1.0.2")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/workspace/{wId}/documents", workspaceId)
                        .header("X-Forwarded-For", "10.1.0.2")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }
}
