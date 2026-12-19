# `spring-rag` Architecture

This document describes the **current-state architecture** of `spring-rag` (grounded directly in the codebase) along with a **target-state roadmap** covering known TODOs, bugs, and production-readiness evolutions.

---

## 1. Overview & Technology Stack

`spring-rag` is a multi-user, workspace-scoped **Retrieval-Augmented Generation (RAG) REST API** that lets users upload PDF documents, extract/chunk/embed them asynchronously, run vector similarity search, and ask grounded questions with source citations.

| Layer | Technology | Version / Notes |
| :--- | :--- | :--- |
| **Runtime & Language** | Java + Spring Boot | Java `25`, Spring Boot `4.2.0`, virtual threads enabled (`spring.threads.virtual.enabled=true`) |
| **AI Framework** | Spring AI | `2.1.0` (`spring-ai-starter-model-google-genai`, `spring-ai-starter-model-google-genai-embedding`, `spring-ai-starter-vector-store-pgvector`) |
| **LLM & Embeddings** | Google Gemini | Chat: `gemini-3.8-flash` (temp `0.1`); Embeddings: `gemini-embedding-2` (`1536` dims, `RETRIEVAL_DOCUMENT`) |
| **Database & Vector Store** | PostgreSQL + pgvector | `pgvector/pgvector:pg16`, Hibernate `ddl-auto: update`, `open-in-view: false`, HNSW cosine index |
| **Object Storage** | Backblaze B2 (S3 API) | AWS SDK S3 `2.60.0` (`S3Client` + `S3Presigner`, path-style access) |
| **Document Processing** | Apache PDFBox & Tika | PDFBox `3.0.8` (validation & page-by-page extraction), Tika `4.3.0` (MIME detection) |
| **Tokenization** | `jtokkit` | `1.1.0` (`O200K_BASE` encoding) |
| **Security & Rate Limiting** | Spring Security, JJWT, Bucket4j | JJWT `0.13.0` (HMAC-SHA), BCrypt passwords, Bucket4j `8.23.0` (in-memory token buckets) |
| **API Docs** | Springdoc OpenAPI | `3.2.1` (Swagger UI with Bearer JWT auth) |

---

## 2. System Context & Container Architecture (C4 Levels 1–2)

```mermaid
flowchart LR
    subgraph Clients["External Clients"]
        USER["End User / API Consumer"]
        SWAGGER["Swagger UI / Postman"]
    end

    subgraph System["spring-rag Application"]
        API["Spring Boot REST API<br/>(Java 25, Virtual Threads, Port 8080)"]
        ASYNC["Async Ingestion Worker<br/>(applicationTaskExecutor)"]
    end

    subgraph External["Data & External Services"]
        PG["PostgreSQL 16 + pgvector<br/>(Relational Tables & HNSW Vector Store)"]
        B2["Backblaze B2 / S3 Storage<br/>(Original PDFs & Extracted Text)"]
        GEMINI["Google Gemini API<br/>(gemini-3.8-flash & gemini-embedding-2)"]
    end

    USER -->|"HTTPS / JSON + Multipart<br/>(Bearer JWT)"| API
    SWAGGER -->|"HTTP / OpenAPI v3"| API
    API -->|"afterCommit trigger"| ASYNC
    API -->|"JPA / JDBC"| PG
    API -->|"PutObject / GetObject / Presign"| B2
    API -->|"ChatClient & similaritySearch"| GEMINI
    ASYNC -->|"GetObject / PutObject"| B2
    ASYNC -->|"JPA Chunks & VectorStore.add/delete"| PG
    ASYNC -->|"Batch Embed (size 64)"| GEMINI
```

### Container Responsibilities
- **Spring Boot REST API**: Exposes versioned `/api/v1/**` endpoints for auth, workspaces, documents, semantic search, chats, and RAG Q&A; handles JWT authentication, rate limiting, quota enforcement, and request tracing.
- **Async Ingestion Worker**: Shares the same JVM process, triggered via `@Async("applicationTaskExecutor")` after database commit of document uploads. Runs PDF text extraction, token chunking, and batched embedding generation.
- **PostgreSQL 16 + pgvector**: Single database hosting both transactional entities (managed by JPA/Hibernate) and vector embeddings (managed by Spring AI's `PgVectorStore` with `initialize-schema: true`, HNSW index, cosine distance).
- **Backblaze B2 / S3**: Stores binary original PDFs and derived UTF-8 extracted text files, plus serves 5-minute pre-signed download URLs directly to clients.
- **Google Gemini API**: Generates document/query embeddings (1536 dimensions) and produces citation-grounded chat completions.

---

## 3. Package & Component Architecture (C4 Level 3)

All source code lives under `com.doc.spring_rag`:

```mermaid
flowchart TD
    subgraph CrossCutting["Cross-Cutting & Config"]
        SEC["security<br/>SecurityConfig, JwtService,<br/>JwtAuthenticationFilter,<br/>RateLimitFilter, RequestIdFilter"]
        CFG["config<br/>S3Config, OpenApiConfig,<br/>StorageProperties, RetrievalProperties,<br/>ChatModelProperties"]
        CMN["common<br/>BaseEntity, AuditableEntity,<br/>SoftDeletableEntity, ApiException,<br/>ApiError, PageResponse,<br/>GlobalExceptionHandler, TestController"]
    end

    subgraph Domain["Domain & API Modules"]
        AUTH["auth<br/>AuthController, AuthService, AuthDtos"]
        USR["user<br/>User, UserRepository,<br/>UserRole, UserStatus"]
        WS["workspace<br/>WorkspaceController, WorkspaceService,<br/>Workspace, WorkspaceRepository"]
        DOC["document<br/>DocumentController, DocumentService,<br/>ingestion/*, storage/*, extract/*"]
        MSG["message<br/>MessageController, MessageService,<br/>Message, MessageRepository"]
    end

    subgraph AI["AI / RAG Pipeline (ai.*)"]
        CHAT["ai.chat<br/>ChatController, ChatService,<br/>ChatTurnService, RagAnswerService,<br/>AnswerGenerator, Chat, ChatDocument"]
        CTX["ai.context<br/>ContextAssembler, PromptContext, Citation"]
        CHUNK["ai.chunk<br/>ChunkSearchController, ChunkSearchService,<br/>ChunkRetrievalService, PdfChunker,<br/>DocumentChunk, DocumentChunkRepository"]
        EMBED["ai.embed<br/>ChunkEmbeddingService,<br/>ChunkVectorMetadata, EmbeddingProperties"]
        TOK["ai.token<br/>TokenCounter (jtokkit)"]
    end

    AUTH --> USR
    AUTH --> SEC
    DOC --> WS
    DOC --> CHUNK
    DOC --> EMBED
    DOC --> CFG
    CHAT --> WS
    CHAT --> DOC
    CHAT --> MSG
    CHAT --> CHUNK
    CHAT --> CTX
    CHAT --> TOK
    CHAT --> CFG
    MSG --> CHAT
    CHUNK --> WS
    CHUNK --> EMBED
    CHUNK --> TOK
    CHUNK --> CFG
    CTX --> TOK
    CTX --> CFG
```

### Module Summary

| Package | Responsibility |
| :--- | :--- |
| `security` | Stateless JWT auth chain, refresh token entity/repo, Bucket4j rate limiting, `X-Request-Id` / MDC tracing |
| `auth` | `/api/v1/auth/**` controller, registration/login/rotation/logout business logic, auth DTOs |
| `user` | User persistence (`users`), `UserRepository`, `UserRole`, `UserStatus` |
| `workspace` | Owner-isolated workspace CRUD, soft deletion, document/chat/byte usage counters |
| `document` | Document controller, service, entity, repository, DTOs, and `LimitProperties` |
| `document.storage` | S3/B2 storage adapter (`StorageService`, `B2StorageService`), `StorageKeyFactory`, `PreSignedUrl` |
| `document.ingestion` | Async ingestion orchestration (`DocumentIngestionService`, `DocumentIngestionStep`) & `DocumentValidator` |
| `document.extract` | Page-by-page PDF text extraction via PDFBox (`\f` page delimiter) |
| `ai.chunk` | Page-aware `TokenTextSplitter` chunking (`500` target tokens, `200` min chars), `DocumentChunk` persistence, pgvector similarity search controller & service |
| `ai.embed` | Batched vector insertion/deletion in pgvector with deterministic UUIDs and scoped metadata |
| `ai.context` | Score filtering, token-budget admission, citation marker numbering (`[1]`, `[2]`, ...), prompt rendering |
| `ai.chat` | Chat CRUD, chat-to-document attachment scoping, multi-turn RAG orchestration, strict grounding system prompt, Gemini `ChatClient` call |
| `ai.token` | Token counting via `jtokkit` (`O200K_BASE`) |
| `message` | Monotonic per-chat message sequencing, user/assistant persistence, cursor-based pagination |
| `common` | JPA base entity hierarchy, `ApiException`, `ApiError`, `PageResponse`, `GlobalExceptionHandler`, `/api/v1/embedding` test endpoint |
| `config` | S3 client/presigner beans, Swagger OpenAPI config, and typed `@ConfigurationProperties` records |

---

## 4. Request Processing, Security & Filter Pipeline

```mermaid
flowchart LR
    REQ["Incoming HTTP Request"] --> RID["RequestIdFilter<br/>(HIGHEST_PRECEDENCE)<br/>Sanitizes/generates X-Request-Id<br/>Sets MDC & response header"]
    RID --> RL["RateLimitFilter<br/>Bucket4j in-memory limits<br/>Key: userId (if valid JWT) or client IP"]
    RL --> JWT["JwtAuthenticationFilter<br/>(before UsernamePasswordAuthenticationFilter)<br/>Parses Bearer JWT & sets ROLE_*"]
    JWT --> AUTHZ["Spring Security Authorization<br/>permitAll: register, login, refresh,<br/>/api/v1/health, swagger/api-docs<br/>ADMIN: /api/v1/admin/**<br/>authenticated: everything else"]
    AUTHZ --> CTRL["@RestController + @Valid"]
    CTRL --> ADV["GlobalExceptionHandler<br/>Returns standardized ApiError JSON"]
```

> **Implementation note:** `RateLimitFilter` and `JwtAuthenticationFilter` are `@Component` servlet filters without an explicit `@Order` on `RateLimitFilter`. `JwtAuthenticationFilter` is also wired into `SecurityFilterChain`; extending `OncePerRequestFilter` prevents double execution. `RateLimitFilter` independently parses the Bearer token via `JwtService` to derive the bucket key (`user:<uuid>` or `clientIp:<ip>`).

### Rate Limits (`RateLimitFilter`)
- `POST /api/v1/auth/login` — **5 requests / minute**
- `POST /api/v1/auth/register` — **5 requests / minute**
- All other `/api/v1/**` paths — **120 requests / minute**
- Exceeding a limit returns HTTP `429 Too Many Requests` with `ApiError` (`code: "TOO_MANY_REQUESTS"`).

### Error Response Contract (`ApiError`)
```json
{
  "code": "VALIDATION_ERROR",
  "message": "email: must be a well-formed email address",
  "requestId": "req_a1b2c3d4",
  "timestamp": "2026-12-19T15:00:00Z"
}
```
Handled centrally by `GlobalExceptionHandler` (validation errors → `400`, malformed JSON → `400`, `ApiException` → domain status, unhandled `RuntimeException` → `409 Conflict` — see Section 10).

---

## 5. Data & Storage Architecture

### 5.1 Entity Base Hierarchy

```mermaid
classDiagram
    class BaseEntity {
        <<MappedSuperclass>>
        +UUID id
        +Instant createdAt
    }
    class AuditableEntity {
        <<MappedSuperclass>>
        +Instant updateAt
    }
    class SoftDeletableEntity {
        <<MappedSuperclass>>
        +Instant deletedAt
        +isDeleted() boolean
        +softDelete() void
    }
    BaseEntity <|-- AuditableEntity
    AuditableEntity <|-- SoftDeletableEntity
    AuditableEntity <|-- User
    SoftDeletableEntity <|-- Workspace
    SoftDeletableEntity <|-- Document
    SoftDeletableEntity <|-- Chat
    BaseEntity <|-- DocumentChunk
    BaseEntity <|-- Message
```

### 5.2 Relational ERD (PostgreSQL 16)

> `RefreshToken` and `ChatDocument` do not extend `BaseEntity`. `DocumentChunk` stores `documentId` as a plain UUID column (no JPA `@ManyToOne` FK constraint), and `User` ownership is referenced by UUID columns (`ownerId`, `uploadedBy`, `createdBy`, `authorId`, `attachedBy`, `user_id`).

```mermaid
erDiagram
    users {
        uuid id PK
        string email UK
        string passwordHash
        string fullName
        string role "USER | ADMIN"
        string status "ACTIVE | ..."
        boolean emailVerified
        timestamp createdAt
        timestamp updateAt
    }

    refresh_tokens {
        uuid id PK
        uuid user_id FK "logical ref -> users.id"
        string token_hash UK "SHA-256 hex (len 64)"
        timestamp expires_at
        boolean revoked
        timestamp created_at
    }

    workspace {
        uuid id PK
        uuid ownerId FK "logical ref -> users.id"
        string name
        string description
        int docCount
        int chatCount
        bigint byteUsed
        timestamp createdAt
        timestamp updateAt
        timestamp deletedAt
    }

    document {
        uuid id PK
        uuid workspace_id FK
        uuid uploadedBy "logical ref -> users.id"
        string displayName
        string originalFileName
        string sourceType "PDF"
        string mimeType
        bigint sizeBytes
        string checkSumSha256
        string storageBucket
        string storageKey
        string extractedKey
        string status "PENDING|UPLOADED|EXTRACTING|CHUNKING|EMBEDDING|READY|COMPLETED|FAILED"
        int pageCount
        int charCount
        string errorCode
        text errorMessage
        timestamp createdAt
        timestamp updateAt
        timestamp deletedAt
    }

    document_chunk {
        uuid id PK
        uuid documentId FK "logical ref -> document.id"
        int chunkIndex
        text content
        int tokenCount
        int charStart
        int charEnd
        int pageNumber
        timestamp createdAt
    }

    chats {
        uuid id PK
        uuid workspace_id FK
        uuid createdBy "logical ref -> users.id"
        string title
        int messageCount
        timestamp lastMessageAt
        timestamp createdAt
        timestamp updateAt
        timestamp deletedAt
    }

    chat_document {
        uuid chatId PK, FK
        uuid documentId PK, FK
        uuid attachedBy "logical ref -> users.id"
        timestamp attachedAt
    }

    message {
        uuid id PK
        uuid chat_id FK
        uuid authorId "nullable (null for ASSISTANT)"
        string messageRole "USER | ASSISTANT"
        text content
        string status "PENDING|STREAMING|COMPLETED|FAILED"
        bigint sequence
        timestamp createdAt
    }

    users ||--o{ refresh_tokens : "has sessions"
    users ||--o{ workspace : "owns"
    workspace ||--o{ document : "contains"
    workspace ||--o{ chats : "contains"
    document ||--o{ document_chunk : "split into"
    chats ||--o{ message : "has turns"
    chats ||--o{ chat_document : "scopes"
    document ||--o{ chat_document : "attached to"
```

### 5.3 Vector Store Schema (`pgvector`)
Managed by Spring AI `PgVectorStore`:
- **Index type**: `hnsw`
- **Distance metric**: `cosine-distance`
- **Dimensions**: `1536` (`gemini-embedding-2`)
- **Vector ID**: Deterministic UUID v3 from `documentId + ":" + chunkIndex` (`ChunkVectorMetadata.vectorId(...)`)
- **Metadata fields** (used for pre-filtering & citation reconstruction):
  - `documentId` (String UUID)
  - `workspaceId` (String UUID)
  - `chunkIndex` (int)
  - `charStart` (int)
  - `charEnd` (int)
  - `pageNumber` (int, optional)

### 5.4 Object Storage Layout (Backblaze B2 / S3)
Generated by `StorageKeyFactory` (filenames sanitized to `[a-zA-Z0-9._-]`, max length `120`):
- **Original PDF**: `<keyPrefix>/w/{workspaceId}/d/{documentId}/original/{sanitizedFileName}`
- **Extracted Text**: `<keyPrefix>/w/{workspaceId}/d/{documentId}/derived/extracted.txt`
- **Downloads**: Temporary S3 pre-signed GET URL (`5 minutes` TTL)

---

## 6. Core Runtime Flows

### 6.1 Authentication & Refresh Token Rotation

```mermaid
sequenceDiagram
    actor C as Client
    participant AC as AuthController
    participant AS as AuthService
    participant DB as PostgreSQL
    participant JWT as JwtService

    C->>AC: POST /api/v1/auth/login (email, password)
    AC->>AS: login(request)
    AS->>DB: findByEmail(normalizedEmail)
    AS->>AS: BCrypt verify + check status == ACTIVE
    AS->>JWT: generateAccessToken(user) (TTL 15m)
    AS->>AS: generate 48B random opaque token + SHA-256 hash
    AS->>DB: INSERT refresh_tokens (tokenHash, expiresAt)
    AS-->>C: 200 AuthResponse (accessToken, refreshToken, user)

    Note over C,DB: Later, when access token expires
    C->>AC: POST /api/v1/auth/refresh (refreshToken)
    AC->>AS: refresh(request)
    AS->>DB: findByTokenHash(sha256(refreshToken))
    AS->>AS: verify not revoked, not expired, user ACTIVE
    AS->>DB: UPDATE existing refresh_token SET revoked = true
    AS->>JWT: generateAccessToken(user)
    AS->>DB: INSERT new refresh_token
    AS-->>C: 200 RefreshResponse (newAccessToken, newRefreshToken)
```

### 6.2 Document Upload & Async Ingestion Pipeline

```mermaid
sequenceDiagram
    actor C as Client
    participant DC as DocumentController
    participant DS as DocumentService
    participant VAL as DocumentValidator
    participant B2 as Backblaze B2 (S3)
    participant DB as PostgreSQL / pgvector
    participant ING as DocumentIngestionService (Async)
    participant STEP as DocumentIngestionStep
    participant EMB as ChunkEmbeddingService
    participant AI as Gemini Embedding API

    C->>DC: POST /api/v1/workspace/{wId}/documents/upload (PDF)
    DC->>DS: upload(wId, file, displayName, ownerId)
    DS->>DB: Verify workspace ownership
    DS->>VAL: validate(file) (size, .pdf, Tika, PDFBox, SHA-256)
    DS->>DS: assertWithinQuota(workspaceBytes)
    DS->>DB: Check SHA-256 dedup within workspace
    alt Duplicate active document exists
        DS-->>C: 200 existing DocumentResponse
    else New document
        DS->>DB: Save Document (PENDING)
        DS->>B2: putObject(originalKey, stream)
        DS->>DB: Update status=UPLOADED & workspace counters
        DS->>ING: afterCommit -> @Async ingestDocument(docId, wId)
        DS-->>DC: saved Document (UPLOADED)
        DC-->>C: 200 DocumentResponse
    end

    Note over ING,AI: Async Ingestion Pipeline (applicationTaskExecutor)
    ING->>STEP: extract(docId, wId)
    STEP->>DB: status = EXTRACTING
    STEP->>B2: getObject(originalKey)
    STEP->>STEP: PdfTextExtractor (page-by-page, "\f" separator)
    STEP->>B2: putObject(derived/extracted.txt)
    STEP->>DB: save extractedKey, pageCount, charCount, status = CHUNKING

    ING->>STEP: chunk(docId)
    STEP->>B2: getAsString(extractedKey)
    STEP->>STEP: PdfChunker (500 tok target, jtokkit count)
    STEP->>DB: delete old chunks + saveAll DocumentChunk, status = EMBEDDING

    ING->>STEP: embedded(docId, wId)
    STEP->>DB: load chunks ordered by chunkIndex
    STEP->>EMB: embedDocument(docId, wId, chunks)
    EMB->>DB: vectorStore.delete(documentId == docId)
    loop Batches of 64
        EMB->>AI: Generate 1536-dim embeddings
        EMB->>DB: vectorStore.add(batch with metadata)
    end

    ING->>STEP: markReady(docId)
    STEP->>DB: status = READY
```

### 6.3 Document Status State Machine

```mermaid
stateDiagram-v2
    [*] --> PENDING : Document created
    PENDING --> UPLOADED : Stored in B2
    PENDING --> FAILED : DOCUMENT_UPLOAD_FAILED
    UPLOADED --> EXTRACTING : Async worker starts
    EXTRACTING --> CHUNKING : Extracted text saved to B2
    EXTRACTING --> FAILED : EXTRACTION_FAILED
    CHUNKING --> EMBEDDING : DocumentChunks persisted
    CHUNKING --> FAILED : CHUNKING_FAILED
    EMBEDDING --> READY : Vectors indexed in pgvector
    EMBEDDING --> FAILED : EMBEDDING_FAILED
    FAILED --> UPLOADED : POST /documents/{id}/retry (TODO re-trigger)
```

*(Note: `DocumentStatus.COMPLETED` is declared in the enum but not currently transitioned to by code.)*

### 6.4 Semantic Chunk Search

```mermaid
sequenceDiagram
    actor C as Client
    participant SC as ChunkSearchController
    participant SS as ChunkSearchService
    participant RS as ChunkRetrievalService
    participant VS as pgvector VectorStore

    C->>SC: POST /api/v1/workspaces/{wId}/search (query, documentIds?, topK?)
    SC->>SS: searchChunks(wId, ownerId, request)
    SS->>SS: Verify workspace ownership
    SS->>RS: retrievedChunks(wId, query, documentIds, topK)
    RS->>RS: Clamp topK (1..maxTopK, default 5)
    RS->>RS: Build filter: workspaceId == wId [AND documentId IN (...)]
    RS->>VS: similaritySearch(SearchRequest)
    VS-->>RS: Ranked Document hits + cosine scores
    RS-->>SS: List of RetrievedChunk
    SS-->>SC: List of RetrievedChunk
    SC-->>C: 200 List of RetrievedChunkResponse
```

### 6.5 Grounded RAG Chat Turn & Token Budgeting

```mermaid
sequenceDiagram
    actor C as Client
    participant MC as MessageController
    participant TS as ChatTurnService
    participant MS as MessageService
    participant RAG as RagAnswerService
    participant RS as ChunkRetrievalService
    participant CA as ContextAssembler
    participant AG as AnswerGenerator
    participant LLM as Gemini Chat API

    C->>MC: POST /api/v1/chats/{chatId}/messages (content)
    MC->>TS: ask(chatId, ownerId, question)
    TS->>MS: Persist USER message (next sequence) & update chat metadata
    TS->>RAG: answer(chat, userMsg)
    RAG->>RAG: Load attached chatDocumentIds (empty = whole workspace)
    RAG->>RS: similaritySearch(workspaceId, question, scopeIds)
    RAG->>MS: historyBefore(chatId, sequence, limit=20)
    RAG->>RAG: Trim history within historyBudget (4000 tokens)
    RAG->>CA: assemble(question, chunks, historyTokens)
    CA->>CA: Filter score >= minEvidenceScore & sort by score desc
    CA->>CA: Admit chunks within remaining token budget
    CA->>CA: Re-order by (documentId, chunkIndex) & number [1], [2]...
    alt No usable evidence chunks
        RAG-->>TS: GroundedAnswer (NO_EVIDENCE_REPLY, grounded=false)
    else Context assembled
        RAG->>AG: generate(question, promptContext, history)
        AG->>LLM: System prompt (strict grounding) + history + numbered sources
        LLM-->>AG: Cited answer text
        AG-->>RAG: Answer content
        RAG-->>TS: GroundedAnswer (content, citations, grounded=true, truncated)
    end
    TS->>MS: Persist ASSISTANT message (COMPLETED or FAILED on exception)
    TS-->>C: 200 ChatTurnResponse (user, assistant, citations, grounded, truncated)
```

**Context-window token budget formula (`ContextAssembler`):**
```text
availableContextTokens = contextWindow
                       - maxOutputTokens
                       - systemPromptReserve
                       - countTokens(question)
                       - min(historyTokens, historyBudget)
```
Each admitted chunk costs `countTokens(chunk.content) + 16` (header allowance).

---

## 7. Complete API Surface

| Area | Method | Path | Auth | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| **Auth** | `POST` | `/api/v1/auth/register` | Public | Register user & issue token pair |
| **Auth** | `POST` | `/api/v1/auth/login` | Public | Authenticate & issue token pair |
| **Auth** | `POST` | `/api/v1/auth/refresh` | Public | Rotate refresh token & renew access token |
| **Auth** | `POST` | `/api/v1/auth/logout` | Bearer | Revoke a single refresh token |
| **Auth** | `POST` | `/api/v1/auth/logout-all` | Bearer | Revoke all refresh tokens for current user |
| **Auth** | `GET` | `/api/v1/auth/me` | Bearer | Get current user profile |
| **Workspace** | `POST` | `/api/v1/workspace` | Bearer | Create workspace |
| **Workspace** | `GET` | `/api/v1/workspace` | Bearer | List user's workspaces |
| **Workspace** | `GET` | `/api/v1/workspace/{workspaceId}` | Bearer | Get workspace details |
| **Workspace** | `PUT` | `/api/v1/workspace/{workspaceId}` | Bearer | Update workspace name/description |
| **Workspace** | `DELETE` | `/api/v1/workspace/{workspaceId}` | Bearer | Soft-delete workspace |
| **Documents** | `POST` | `/api/v1/workspace/{wId}/documents/upload` | Bearer | Upload PDF & trigger async ingestion |
| **Documents** | `GET` | `/api/v1/workspace/{wId}/documents` | Bearer | Paginated/filtered document list |
| **Documents** | `GET` | `/api/v1/documents/{documentId}` | Bearer | Get document metadata |
| **Documents** | `GET` | `/api/v1/documents/{documentId}/download` | Bearer | Get 5-minute pre-signed B2 download URL |
| **Documents** | `GET` | `/api/v1/documents/{documentId}/content` | Bearer | Read sliced extracted text (`offset`, `limit`) |
| **Documents** | `POST` | `/api/v1/documents/{documentId}/retry` | Bearer | Reset `FAILED` document to `UPLOADED` |
| **Documents** | `DELETE` | `/api/v1/documents/{documentId}` | Bearer | Soft-delete document & adjust quota |
| **Search** | `POST` | `/api/v1/workspaces/{wId}/search` | Bearer | Vector similarity search across chunks |
| **Chats** | `POST` | `/api/v1/workspace/{wId}/chats` | Bearer | Create chat (optional attached docs) |
| **Chats** | `GET` | `/api/v1/workspace/{wId}/chats` | Bearer | List chats in workspace |
| **Chats** | `GET` | `/api/v1/chats/{chatId}` | Bearer | Get chat details |
| **Chats** | `PUT` | `/api/v1/chats/{chatId}` | Bearer | Update chat title |
| **Chats** | `DELETE` | `/api/v1/chats/{chatId}` | Bearer | Soft-delete chat |
| **Chats** | `POST` | `/api/v1/chats/{chatId}/documents` | Bearer | Attach documents to chat |
| **Chats** | `GET` | `/api/v1/chats/{chatId}/documents` | Bearer | List documents attached to chat |
| **Chats** | `DELETE` | `/api/v1/chats/{chatId}/documents/{docId}` | Bearer | Detach document from chat |
| **Messages** | `POST` | `/api/v1/chats/{chatId}/messages` | Bearer | Send question & get grounded RAG answer |
| **Messages** | `GET` | `/api/v1/chats/{chatId}/messages` | Bearer | Cursor-paginated message history (`beforeSeq`, `limit`) |
| **Diagnostics** | `GET` | `/api/v1/embedding?text=...` | Bearer | Test embedding generation directly |

---

## 8. Configuration Reference

Configured via `src/main/resources/application.yaml` (imports optional `.env`) and `@ConfigurationProperties` records:

| Prefix / Key | Default | Bound Record / Usage |
| :--- | :--- | :--- |
| `app.jwt.secret` | dev fallback string | `JwtProperties` — HMAC-SHA key material (override in prod) |
| `app.jwt.access-token-ttl-seconds` | `900` (15 min) | `JwtProperties` |
| `app.jwt.refresh-token-ttl-seconds` | `604800` (7 days) | `JwtProperties` |
| `app.jwt.refresh-token-cleanup-retention-days` | `7` | `JwtProperties` |
| `app.storage.*` | env vars (`STORAGE_*`) | `StorageProperties` — `endpoint`, `region`, `bucket`, `keyPrefix`, `keyId`, `applicationKey`, `pathStyleAccess=true` |
| `app.limits.max-file-bytes` | `26214400` (25 MiB) | `LimitProperties` |
| `app.limits.workspace-bytes` | `524288000` (500 MiB) | `LimitProperties` |
| `app.limits.max-pdf-pages` | `800` | `LimitProperties` |
| `app.embedding.batch-size` | `64` | `EmbeddingProperties` |
| `app.retrieval.top-k` | `5` | `RetrievalProperties` |
| `app.retrieval.max-top-k` | `20` | `RetrievalProperties` |
| `app.retrieval.similarity-threshold` | `0.0` | `RetrievalProperties` |
| `app.chat.context-window` | `128000` | `ChatModelProperties` |
| `app.chat.max-output-tokens` | `1500` | `ChatModelProperties` |
| `app.chat.system-prompt-reserve` | `400` | `ChatModelProperties` |
| `app.chat.history-budget` | `4000` | `ChatModelProperties` |
| `app.chat.min-evidence-score` | `0.0` | `ChatModelProperties` |
| `app.chat.encoding` | `O200K_BASE` | `ChatModelProperties` *(currently hardcoded in `TokenCounter`)* |
| `spring.ai.google.genai.api-key` | `${GEMINI_API_KEY}` | Gemini chat & embedding auth |

---

## 9. Deployment & Local Development Topology

```mermaid
flowchart LR
    DEV["Developer / Tests<br/>(Maven Wrapper / Postman)"] -->|"localhost:8080"| APP["spring-rag JVM<br/>(TZ=UTC forced)"]
    APP -->|"localhost:5442"| DOCKER["Docker Compose<br/>pgvector/pgvector:pg16<br/>(volume: postgres_data)"]
    APP -->|"HTTPS"| B2_CLOUD["Backblaze B2 Cloud Bucket"]
    APP -->|"HTTPS"| GEMINI_CLOUD["Google Gemini API"]
```

- **Timezone handling**: `SpringRagApplication.main()`, `spring-boot-maven-plugin`, `maven-surefire-plugin`, and Hibernate all force `UTC` to prevent PgJDBC from sending legacy `Asia/Calcutta` timezone IDs rejected by Postgres 16.
- **Database healthcheck**: Configured in `docker-compose.yml` with `pg_isready -U spring-rag -d spring-rag`.
- **Tests**: Unit/integration tests under `src/test/java/...` (`skipTests=true` by default in `pom.xml`).

---

## 10. Current-State Gaps, Risks & Target-State Roadmap

| Priority | Area | Current Observation | Recommended Target State |
| :--- | :--- | :--- | :--- |
| **High** | **Document deletion & retry** | `DocumentService.retry()` resets status to `UPLOADED` without re-triggering ingestion (`TODO`). `delete()` only soft-deletes the DB row (`TODO` for chats/chunks) and leaves pgvector embeddings and B2 objects orphaned. | Re-trigger `ingestAfterCommit` on retry. On delete, cascade/cleanup `chat_document`, `document_chunk`, pgvector embeddings (via `ChunkEmbeddingService.deleteDocumentEmbedding`), and B2 objects (or schedule an async garbage collector). |
| **High** | **History trimming order bug** | `MessageService.historyBefore(...)` returns messages **oldest-first**, and `RagAnswerService.trimmedHistory(...)` iterates from index `0` then reverses—dropping the *newest* messages instead of the oldest and inverting order. | Iterate newest-first (or reverse before budgeting) so the most recent turns fit inside `historyBudget` and end up in chronological order. |
| **High** | **MIME validation** | `DocumentValidator.validate()` calls `tika.detect(file.getOriginalFilename())` (filename only); `detectMimeType(file)` (stream inspection) is unused. | Use `detectMimeType(file)` so magic bytes are verified against the `.pdf` extension. |
| **High** | **Exception-to-HTTP mapping** | `GlobalExceptionHandler` catches generic `RuntimeException` and returns `409 Conflict` (with error attr `MALFORMED_REQUEST`), turning "not found" errors into `409` instead of `404`. | Replace generic `RuntimeException` throws in services with `ApiException` (`404 NOT_FOUND`, `409 CONFLICT`, `400 BAD_REQUEST`) and add a safe `500` fallback handler. |
| **Medium** | **Workspace update duplicate check** | `WorkspaceService.updateWorkspace()` calls `existsByOwnerAndName(ownerId, name)` without excluding the workspace being updated, rejecting description-only updates. | Exclude the current `workspaceId` when checking name uniqueness. |
| **Medium** | **Schema migrations** | Uses Hibernate `ddl-auto: update`, which is unsafe for production schema evolution and index management. | Introduce **Flyway** or **Liquibase** versioned SQL migrations (including explicit FK constraints and indexes on `documentId`, `workspaceId`, `chatId`). |
| **Medium** | **Distributed rate limiting** | `RateLimitFilter` stores Bucket4j buckets in an unbounded in-memory `ConcurrentHashMap` (does not share state across replicas and can grow indefinitely). | Back Bucket4j with **Redis** (or a bounded Caffeine cache for single-node deployments) and make limits configurable via properties. |
| **Medium** | **Refresh token cleanup & health** | `AuthService.purgeStaleRefreshTokens()` has no `@Scheduled` trigger. `SecurityConfig` permits `/api/v1/health`, but no controller implements it. | Add `@EnableScheduling` + `@Scheduled` job for token pruning, and add Spring Boot Actuator (`/actuator/health`) or a `/api/v1/health` controller checking DB/vector/B2 readiness. |
| **Medium** | **API consistency & hardening** | Routes mix `/api/v1/workspace/...` (singular) and `/api/v1/workspaces/...` (plural search). `TestController` exposes `/api/v1/embedding` in all environments. `TokenCounter` hardcodes `O200K_BASE` instead of reading `ChatModelProperties.encoding()`. | Standardize on `/api/v1/workspaces/...` (with deprecation window if needed), gate `TestController` behind a `dev` profile, and inject `ChatModelProperties` into `TokenCounter`. |
| **Low** | **Ingestion reliability** | `@Async` in-memory execution drops in-flight jobs if the JVM restarts mid-ingestion. | Add a DB-backed job queue / outbox pattern (or message broker) with idempotent step retries and dead-letter tracking for failed PDFs. |
