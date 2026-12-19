# spring-rag

A multi-user, workspace-scoped **Retrieval-Augmented Generation (RAG) REST API** built with **Spring Boot**, **Spring AI**, **PostgreSQL + pgvector**, **Google Gemini**, and **Backblaze B2 (S3-compatible) object storage**.

Upload PDF documents into isolated workspaces, process them asynchronously into vector embeddings, search chunks semantically, and hold citation-grounded conversations scoped to your documents.

---

## Features

- **JWT Authentication & Session Management** — User registration, login, BCrypt password hashing, short-lived JWT access tokens, opaque refresh token rotation (SHA-256 hashed in DB), single-device logout, and logout-all.
- **Workspace Isolation & Quotas** — Owner-scoped CRUD workspaces with soft deletion and tracked `docCount`, `chatCount`, and `byteUsed` usage quotas.
- **PDF Document Management** — Upload validation (size limit, `.pdf` extension, MIME type, PDFBox readability/encryption/page limit checks), SHA-256 deduplication within a workspace, paginated search/filtering, 5-minute pre-signed download URLs, and sliced extracted-text viewing.
- **Asynchronous Ingestion Pipeline** — Runs on Java 25 virtual threads after database commit:
  1. Page-by-page PDF text extraction (`PDFBox`) → stored in B2/S3
  2. Token-based chunking (`TokenTextSplitter` + `jtokkit`) → persisted in PostgreSQL
  3. Batched embedding generation (`gemini-embedding-2`, 1536 dimensions) → indexed in `pgvector` (HNSW, cosine distance)
- **Semantic Chunk Search** — Vector similarity search scoped by workspace and optional `documentIds` filter with clamped `topK`.
- **Grounded RAG Chat & Citations** — Multi-turn chats with optional attached-document scoping, cursor-paginated message history, token-budgeted context assembly, strict grounding system prompt, and numbered source citations (`[1]`, `[2]`, …) with page and character offsets.
- **Operational Guardrails** — In-memory Bucket4j rate limiting, `X-Request-Id` correlation headers + SLF4J MDC logging, centralized `ApiError` responses, and OpenAPI/Swagger UI with Bearer JWT support.

---

## Architecture

```mermaid
flowchart LR
    C["Client / Swagger UI / Postman"] -->|"REST + Bearer JWT"| API["spring-rag API<br/>(Spring Boot 4.2, Java 25)"]
    API -->|"JPA + HNSW Vector Search"| PG["PostgreSQL 16 + pgvector"]
    API -->|"PDFs, Extracted Text & Presigned URLs"| B2["Backblaze B2 / S3"]
    API -->|"Chat & Embeddings"| AI["Google Gemini API"]
```

For full C4 diagrams, relational ERD, ingestion state machine, sequence diagrams, and target-state roadmap, see [`docs/architecture.md`](docs/architecture.md).

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language & Framework** | Java `25`, Spring Boot `4.2.0` (virtual threads enabled) |
| **AI & Vector Search** | Spring AI `2.1.0`, Google Gemini (`gemini-3.8-flash` chat, `gemini-embedding-2` embeddings), `pgvector` |
| **Database** | PostgreSQL `16` (`pgvector/pgvector:pg16`), Spring Data JPA / Hibernate |
| **Object Storage** | Backblaze B2 (S3-compatible) via AWS SDK S3 `2.60.0` |
| **PDF & Token Processing** | Apache PDFBox `3.0.8`, Apache Tika `4.3.0`, `jtokkit` `1.1.0` (`O200K_BASE`) |
| **Security & Docs** | Spring Security, JJWT `0.13.0`, Bucket4j `8.23.0`, Springdoc OpenAPI `3.2.1` |

---

## Prerequisites

- **Java 25** (JDK 25 installed and on `PATH`)
- **Docker & Docker Compose** (for PostgreSQL 16 + `pgvector`)
- **Google Gemini API key**
- **Backblaze B2** bucket (or any S3-compatible object store) with endpoint, region, bucket name, key ID, and application key

---

## Getting Started

### 1. Configure environment variables

Create a `.env` file in the project root (copy `.env.example` and fill in your secrets; loaded via `spring.config.import: optional:file:.env[.properties]`):

```properties
# Server & Database (defaults match docker-compose.yml)
SERVER_PORT=8080
DB_URL=jdbc:postgresql://localhost:5442/spring-rag
DB_USER=spring-rag
DB_PASS=spring-rag

# JWT (override with a strong secret at least 32 bytes long)
JWT_SECRET=change-me-in-production-at-least-32-bytes-long
JWT_ACCESS_TTL_SECONDS=900
JWT_REFRESH_TTL_SECONDS=604800

# Google Gemini
GEMINI_API_KEY=your-gemini-api-key

# Backblaze B2 / S3-compatible storage
STORAGE_ENDPOINT=https://s3.us-west-004.backblazeb2.com
STORAGE_REGION=us-west-004
STORAGE_BUCKET=your-bucket-name
STORAGE_KEY_PREFIX=spring-rag
STORAGE_KEY_ID=your-key-id
STORAGE_APPLICATION_KEY=your-application-key
```

### 2. Start PostgreSQL + pgvector

```bash
docker compose up -d
```

This starts `pgvector/pgvector:pg16` on `localhost:5442` (`spring-rag` / `spring-rag`).

### 3. Run the application

**macOS / Linux:**
```bash
./mvnw spring-boot:run
```

**Windows (PowerShell):**
```powershell
.\mvnw.cmd spring-boot:run
```

> The app enforces UTC timezone in `SpringRagApplication`, Maven run, and Surefire test configs to avoid PgJDBC legacy timezone rejections on PostgreSQL 16.

### 4. Open Swagger UI

Once running, open:
- **Swagger UI:** `http://localhost:8080/swagger-ui.html`
- **OpenAPI JSON:** `http://localhost:8080/v3/api-docs`

Click **Authorize** and paste the `accessToken` returned from `/api/v1/auth/register` or `/api/v1/auth/login`.

---

## Quickstart (End-to-End API Flow)

```bash
# 1. Register a user (save the returned accessToken)
curl -X POST http://localhost:8080/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{"email":"dev@example.com","password":"Password123!","fullName":"Dev User"}'

export TOKEN="<accessToken>"

# 2. Create a workspace (save the returned id)
curl -X POST http://localhost:8080/api/v1/workspace \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"name":"Research","description":"PDF knowledge base"}'

export WID="<workspaceId>"

# 3. Upload a PDF (triggers async extract -> chunk -> embed pipeline)
curl -X POST "http://localhost:8080/api/v1/workspace/$WID/documents/upload" \
  -H "Authorization: Bearer $TOKEN" \
  -F "file=@./sample.pdf" \
  -F "displayName=Sample Doc"

# 4. Poll document status until READY
curl "http://localhost:8080/api/v1/documents/<documentId>" \
  -H "Authorization: Bearer $TOKEN"

# 5. Semantic chunk search
curl -X POST "http://localhost:8080/api/v1/workspaces/$WID/search" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"query":"main findings","topK":5}'

# 6. Create a chat (optionally attach documentIds to scope answers)
curl -X POST "http://localhost:8080/api/v1/workspace/$WID/chats" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"title":"Q&A Session","documentIds":["<documentId>"]}'

# 7. Ask a grounded question
curl -X POST "http://localhost:8080/api/v1/chats/<chatId>/messages" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"content":"Summarize the key takeaways with citations."}'
```

---

## API Reference

| Group | Method | Endpoint | Auth | Description |
| :--- | :--- | :--- | :--- | :--- |
| **Auth** | `POST` | `/api/v1/auth/register` | Public | Register a new user |
| **Auth** | `POST` | `/api/v1/auth/login` | Public | Login & issue access/refresh tokens |
| **Auth** | `POST` | `/api/v1/auth/refresh` | Public | Rotate refresh token & issue new tokens |
| **Auth** | `POST` | `/api/v1/auth/logout` | Bearer | Revoke a single refresh token |
| **Auth** | `POST` | `/api/v1/auth/logout-all` | Bearer | Revoke all refresh tokens for current user |
| **Auth** | `GET` | `/api/v1/auth/me` | Bearer | Get authenticated user profile |
| **Workspace** | `POST` | `/api/v1/workspace` | Bearer | Create workspace |
| **Workspace** | `GET` | `/api/v1/workspace` | Bearer | List user's workspaces |
| **Workspace** | `GET` | `/api/v1/workspace/{workspaceId}` | Bearer | Get workspace details |
| **Workspace** | `PUT` | `/api/v1/workspace/{workspaceId}` | Bearer | Update workspace name/description |
| **Workspace** | `DELETE` | `/api/v1/workspace/{workspaceId}` | Bearer | Soft-delete workspace |
| **Documents** | `POST` | `/api/v1/workspace/{wId}/documents/upload` | Bearer | Upload PDF & start async ingestion |
| **Documents** | `GET` | `/api/v1/workspace/{wId}/documents` | Bearer | List/search documents (paginated) |
| **Documents** | `GET` | `/api/v1/documents/{documentId}` | Bearer | Get document metadata & status |
| **Documents** | `GET` | `/api/v1/documents/{documentId}/download` | Bearer | Get pre-signed download URL (5 min TTL) |
| **Documents** | `GET` | `/api/v1/documents/{documentId}/content` | Bearer | Read extracted text (`offset`, `limit`) |
| **Documents** | `POST` | `/api/v1/documents/{documentId}/retry` | Bearer | Reset a `FAILED` document to `UPLOADED` |
| **Documents** | `DELETE` | `/api/v1/documents/{documentId}` | Bearer | Soft-delete document & adjust quota |
| **Search** | `POST` | `/api/v1/workspaces/{wId}/search` | Bearer | Semantic vector search over chunks |
| **Chats** | `POST` | `/api/v1/workspace/{wId}/chats` | Bearer | Create chat (with optional `documentIds`) |
| **Chats** | `GET` | `/api/v1/workspace/{wId}/chats` | Bearer | List chats in workspace |
| **Chats** | `GET` | `/api/v1/chats/{chatId}` | Bearer | Get chat details |
| **Chats** | `PUT` | `/api/v1/chats/{chatId}` | Bearer | Rename chat |
| **Chats** | `DELETE` | `/api/v1/chats/{chatId}` | Bearer | Soft-delete chat |
| **Chats** | `POST` | `/api/v1/chats/{chatId}/documents` | Bearer | Attach documents to chat |
| **Chats** | `GET` | `/api/v1/chats/{chatId}/documents` | Bearer | List documents attached to chat |
| **Chats** | `DELETE` | `/api/v1/chats/{chatId}/documents/{docId}` | Bearer | Detach document from chat |
| **Messages** | `POST` | `/api/v1/chats/{chatId}/messages` | Bearer | Ask a question & get cited RAG reply |
| **Messages** | `GET` | `/api/v1/chats/{chatId}/messages` | Bearer | Cursor-paginated history (`beforeSeq`, `limit`) |
| **Test** | `GET` | `/api/v1/embedding?text=...` | Bearer | Test embedding output directly |

> **Note:** Workspace, document, and chat routes use singular `/api/v1/workspace/...`, while chunk search uses plural `/api/v1/workspaces/{wId}/search`.

### Rate Limits
- `POST /api/v1/auth/login` — `5` requests / min
- `POST /api/v1/auth/register` — `5` requests / min
- Other `/api/v1/**` routes — `120` requests / min

Buckets are keyed by authenticated `userId` (or client IP when unauthenticated).

---

## Key Configuration Defaults

Defined in [`src/main/resources/application.yaml`](src/main/resources/application.yaml):

| Property | Default | Description |
| :--- | :--- | :--- |
| `app.limits.max-file-bytes` | `26214400` (25 MiB) | Maximum upload size per PDF |
| `app.limits.workspace-bytes` | `524288000` (500 MiB) | Storage quota per workspace |
| `app.limits.max-pdf-pages` | `800` | Maximum page count per PDF |
| `app.embedding.batch-size` | `64` | Chunks embedded per vector-store batch |
| `app.retrieval.top-k` / `max-top-k` | `5` / `20` | Default and max chunks retrieved |
| `app.retrieval.similarity-threshold` | `0.0` | Minimum cosine similarity filter |
| `app.chat.context-window` | `128000` | Total model context token window |
| `app.chat.max-output-tokens` | `1500` | Reserved tokens for assistant reply |
| `app.chat.system-prompt-reserve` | `400` | Reserved tokens for system prompt |
| `app.chat.history-budget` | `4000` | Max tokens allocated to prior chat history |
| `app.chat.min-evidence-score` | `0.0` | Minimum chunk score required to ground an answer |

---

## Project Structure

```text
spring-rag/
├── docker-compose.yml                  # Local PostgreSQL 16 + pgvector container
├── docs/
│   └── architecture.md                 # Detailed architecture, diagrams & roadmap
├── postman/
│   ├── spring-rag.postman_collection.json
│   └── spring-rag.local.postman_environment.json
├── src/main/java/com/doc/spring_rag/
│   ├── SpringRagApplication.java       # Entry point (@EnableAsync, @EnableJpaAuditing, UTC)
│   ├── ai/
│   │   ├── chat/                       # Chat CRUD, doc scoping, RagAnswerService, AnswerGenerator
│   │   ├── chunk/                      # PdfChunker, DocumentChunk, vector similarity search
│   │   ├── context/                    # ContextAssembler, PromptContext, Citation
│   │   ├── embed/                      # ChunkEmbeddingService, pgvector metadata
│   │   └── token/                      # TokenCounter (jtokkit O200K_BASE)
│   ├── auth/                           # AuthController, AuthService & AuthDtos
│   ├── common/                         # Base entities, ApiError, PageResponse, ApiException, GlobalExceptionHandler, TestController
│   ├── config/                         # S3Config, OpenApiConfig & @ConfigurationProperties records
│   ├── document/                       # Document CRUD, repository, entity & DTOs
│   │   ├── extract/                    # PdfTextExtractor (PDFBox)
│   │   ├── ingestion/                  # DocumentIngestionService/Step, DocumentValidator
│   │   └── storage/                    # StorageService, B2StorageService, StorageKeyFactory, PreSignedUrl
│   ├── message/                        # Message persistence & cursor pagination
│   ├── security/                       # SecurityConfig, JWT, RateLimitFilter, RequestIdFilter, RefreshToken
│   ├── user/                           # User entity, repository & enums
│   └── workspace/                      # Workspace CRUD & usage tracking
└── src/test/java/com/doc/spring_rag/   # Integration & step tests
```

---

## Testing & Postman

`pom.xml` sets `<skipTests>true</skipTests>` by default. Run tests explicitly with:

```bash
./mvnw test -DskipTests=false
```

*(Windows PowerShell: `.\mvnw.cmd test -DskipTests=false`)*

To test interactively with **Postman**, import:
1. [`postman/spring-rag.postman_collection.json`](postman/spring-rag.postman_collection.json)
2. [`postman/spring-rag.local.postman_environment.json`](postman/spring-rag.local.postman_environment.json)

---

## Known Limitations & Roadmap

- `POST /api/v1/documents/{documentId}/retry` resets status to `UPLOADED` but does not yet re-trigger async ingestion (`TODO`).
- `DELETE /api/v1/documents/{documentId}` soft-deletes the document and updates quotas, but does not yet clean up related chunks, pgvector embeddings, chat links, or B2 objects (`TODO`).
- `AuthService.purgeStaleRefreshTokens()` is implemented but not yet scheduled.
- `/api/v1/health` is permitted in `SecurityConfig` but has no controller endpoint yet.
- Rate limiting is in-memory (single-instance) and schema updates use Hibernate `ddl-auto: update` rather than Flyway/Liquibase.
- See [`docs/architecture.md`](docs/architecture.md#10-current-state-gaps-risks--target-state-roadmap) for additional observations (history trimming order, stream-based MIME detection, exception status mapping, and workspace rename validation).
