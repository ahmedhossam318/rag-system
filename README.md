# RAG System — Java/Spring Stack

> Retrieval-Augmented Generation system built with Spring Boot 3, LangChain4j, Qdrant, PostgreSQL, and Redis.

---

## What is RAG?

RAG (Retrieval-Augmented Generation) enhances LLM responses by dynamically retrieving relevant context from your own knowledge base before generating an answer. Instead of relying on model training data, the system fetches grounding information at inference time.

```
User Query → Embed → Search Vector DB → Top-K Chunks → LLM → Grounded Answer + Citations
```

**Why RAG over Fine-tuning?**
- No retraining cost when knowledge changes — just re-index documents
- Knowledge is traceable: every answer cites its source chunks
- Works on private/proprietary data the LLM was never trained on
- Update knowledge base in minutes, not days

---

## Architecture (Two Pipelines)

### Indexing Pipeline (Offline / Batch)

```
Raw Docs (PDF, DOCX, HTML)
    │
    ▼
[Apache Tika Parser]         ← detects format, extracts clean text + metadata
    │
    ▼
[DocumentChunkingService]    ← splits into overlapping chunks (512 tokens, 50 overlap)
    │
    ▼
[EmbeddingModel]             ← text-embedding-3-small (OpenAI) or all-MiniLM-L6-v2 (local)
    │
    ▼
[Qdrant VectorStore]         ← stores vectors + payload metadata
    +
[PostgreSQL]                 ← stores document status, chunk records, conversations
```

### Query Pipeline (Online / Real-time)

```
User Query
    │
    ▼
[Query Rewriter]             ← LLM rephrases ambiguous follow-up questions
    │
    ▼
[HybridSearchService]        ← Dense (cosine) + Sparse (BM25) → RRF fusion
    │
    ▼
[RerankingService]           ← Cross-encoder reranking (Cohere / BGE-Reranker)
    │
    ▼
[PromptBuilderService]       ← system prompt + context chunks + chat history
    │
    ▼
[RagAssistant @AiService]    ← LangChain4j declarative RAG chain → GPT-4o / Claude
    │
    ▼
[Response + Citations]       ← structured answer with [Source: file, Page: N]
```

---

## Technology Stack

| Layer | Technology | Version |
|---|---|---|
| Java | Java 21 LTS (Virtual Threads) | 21 |
| Build | Maven | 3.9.x |
| Framework | Spring Boot | 3.4.x |
| RAG Engine | LangChain4j | 0.36.0 |
| Vector DB | Qdrant | 1.9.x |
| Relational DB | PostgreSQL | 16 |
| Cache / Memory | Redis | 7.2 |
| Document Parsing | Apache Tika | 2.9.2 |
| PDF Parsing (fine-grained) | Apache PDFBox | 3.0.2 |
| Embeddings | OpenAI text-embedding-3-small | via LangChain4j |
| Local Embeddings (fallback) | DJL + all-MiniLM-L6-v2 | 0.28.0 |
| LLM | GPT-4o / Claude Sonnet | via LangChain4j |
| Reranking | Cohere Rerank or BGE-Reranker-v2 | via API |
| Observability | Micrometer + Prometheus + Grafana | Boot 3.4 |
| Tracing | OpenTelemetry + OTLP | Boot 3.4 |
| Migrations | Flyway | 10.x |
| Security | Spring Security + JWT | Boot 3.4 |
| Resilience | Resilience4j (circuit breaker) | 2.x |
| Load Testing | Gatling | 3.11.x |

### Framework Choice: LangChain4j vs Spring AI

| | LangChain4j 0.36 | Spring AI 1.0.0-M6 |
|---|---|---|
| RAG abstractions | Mature (`EmbeddingStore`, `ContentRetriever`, `RetrievalAugmentor`) | Good (Advisors API) |
| `@AiService` pattern | Yes — interface-driven, like Feign | No direct equivalent |
| Spring Boot integration | Via `langchain4j-spring-boot-starter` | Native auto-config |
| Community tutorials | Large | Growing |
| Production readiness | High | Milestone (API shifting) |

**Decision: LangChain4j** — better RAG control, mature interface abstraction, larger community.

---

## Project Structure

```
rag-system/
├── pom.xml                          ← Parent POM (multi-module)
├── docker-compose.yml               ← Qdrant + PostgreSQL + Redis + API + Grafana
├── docker-compose.override.yml      ← Dev overrides (hot reload, debug port 5005)
├── .env.example                     ← Required environment variables
├── README.md
│
├── rag-api/                         ← Spring Boot API module
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│       ├── main/
│       │   ├── java/com/rag/system/
│       │   │   ├── RagApplication.java
│       │   │   ├── config/
│       │   │   │   ├── LangChain4jConfig.java           ← core RAG bean wiring
│       │   │   │   ├── QdrantConfig.java                ← @ConfigurationProperties
│       │   │   │   ├── QdrantCollectionInitializer.java ← creates collection on startup
│       │   │   │   ├── RedisConfig.java
│       │   │   │   ├── SecurityConfig.java
│       │   │   │   └── OpenApiConfig.java
│       │   │   ├── api/
│       │   │   │   ├── controller/
│       │   │   │   │   ├── ChatController.java           ← POST /api/v1/chat
│       │   │   │   │   ├── DocumentController.java       ← POST /api/v1/documents/upload
│       │   │   │   │   └── HealthController.java
│       │   │   │   ├── dto/
│       │   │   │   │   ├── ChatRequest.java              ← Java 21 record
│       │   │   │   │   ├── ChatResponse.java
│       │   │   │   │   ├── IngestResponse.java
│       │   │   │   │   ├── DocumentUploadRequest.java
│       │   │   │   │   └── DocumentStatusResponse.java
│       │   │   │   └── advice/
│       │   │   │       └── GlobalExceptionHandler.java
│       │   │   ├── domain/
│       │   │   │   ├── model/
│       │   │   │   │   ├── Document.java                 ← JPA entity
│       │   │   │   │   ├── DocumentChunk.java
│       │   │   │   │   ├── ConversationSession.java
│       │   │   │   │   └── DocumentStatus.java           ← enum
│       │   │   │   └── repository/
│       │   │   │       ├── DocumentRepository.java
│       │   │   │       └── ConversationRepository.java
│       │   │   ├── service/
│       │   │   │   ├── ingestion/
│       │   │   │   │   ├── DocumentIngestionService.java ← loads + ingests files
│       │   │   │   │   ├── DocumentChunkingService.java
│       │   │   │   │   ├── EmbeddingService.java
│       │   │   │   │   └── parser/
│       │   │   │   │       ├── DocumentParser.java       ← interface
│       │   │   │   │       ├── TikaDocumentParser.java
│       │   │   │   │       ├── PdfBoxDocumentParser.java
│       │   │   │   │       └── PlainTextParser.java
│       │   │   │   ├── retrieval/
│       │   │   │   │   ├── RetrievalService.java
│       │   │   │   │   ├── HybridSearchService.java      ← dense + sparse + RRF
│       │   │   │   │   └── RerankingService.java
│       │   │   │   └── generation/
│       │   │   │       ├── RagChatService.java
│       │   │   │       ├── PromptBuilderService.java
│       │   │   │       └── StreamingChatService.java
│       │   │   ├── infrastructure/
│       │   │   │   ├── vectorstore/
│       │   │   │   │   └── QdrantVectorStoreAdapter.java
│       │   │   │   └── cache/
│       │   │   │       └── SemanticCacheService.java     ← Redis similarity cache
│       │   │   └── aiservice/
│       │   │       ├── RagAssistant.java                 ← @AiService interface
│       │   │       └── DocumentSummarizer.java
│       │   └── resources/
│       │       ├── application.yml
│       │       ├── application-dev.yml
│       │       ├── application-prod.yml
│       │       ├── prompts/
│       │       │   ├── rag-system-prompt.txt
│       │       │   └── summarization-prompt.txt
│       │       └── db/migration/
│       │           ├── V1__create_documents_table.sql
│       │           ├── V2__create_chunks_table.sql
│       │           └── V3__create_conversations_table.sql
│       └── test/
│           └── java/com/rag/system/
│               ├── RagApplicationTests.java              ← context smoke test
│               ├── ingestion/
│               │   └── DocumentIngestionServiceTest.java ← Testcontainers
│               ├── integration/
│               │   ├── RagPipelineIntegrationTest.java
│               │   └── DocumentIngestionIntegrationTest.java
│               └── unit/
│                   ├── ChunkingServiceTest.java
│                   └── RetrievalServiceTest.java
│
└── rag-common/                      ← Shared models and utilities
    ├── pom.xml
    └── src/main/java/com/rag/system/common/
        ├── exception/
        │   ├── DocumentProcessingException.java
        │   └── EmbeddingException.java
        └── util/
            ├── TokenCounter.java
            └── ChunkingUtils.java
```

---

## 5-Phase Build & Learning Plan

### Phase 1 — Foundation (Week 1-2) ✅ Start Here

**Goal:** End-to-end RAG in a single Spring Boot module.

| Task | Details |
|---|---|
| Project scaffold | Maven multi-module, Java 21, Spring Boot 3.4 |
| LangChain4j setup | `langchain4j-spring-boot-starter` + OpenAI starter |
| Qdrant | Single Docker container, no compose yet |
| `@AiService` | `RagAssistant` interface — `chat(sessionId, message)` |
| Easy ingestion | `langchain4j-easy-rag` — load one PDF from `resources/docs/` |
| REST endpoint | `POST /api/v1/chat` → calls the assistant |
| Integration test | Testcontainers for Qdrant |

**Key concepts:** `EmbeddingModel` vs `ChatLanguageModel`, `EmbeddingStoreIngestor`, `TextSegment`, `ContentRetriever`

**Milestone:** Ask a question about a PDF → get a grounded answer with citations.

---

### Phase 2 — Ingestion Pipeline (Week 3-4)

**Goal:** Replace easy-rag with a robust, production-grade ingestion pipeline.

| Task | Details |
|---|---|
| Document parsers | `TikaDocumentParser` (PDF, DOCX, HTML) + `PdfBoxDocumentParser` |
| Chunking service | 512 tokens, 50 overlap, `OpenAiTokenizer` for counting |
| Status tracking | PostgreSQL: `UPLOADED → PARSING → CHUNKING → EMBEDDING → INDEXED → FAILED` |
| Upload endpoint | `POST /api/v1/documents/upload` (`MultipartFile`) |
| Flyway migrations | V1–V3: documents, chunks, conversations tables |
| Async ingestion | `@Async` on virtual thread executor |
| Deduplication | SHA-256 content hash → skip already-indexed documents |
| Metadata in Qdrant | `documentId`, `chunkIndex`, `sourceFile`, `pageNumber` in payload |

**Milestone:** Upload a 50-page PDF via API → poll status → query its content.

---

### Phase 3 — Retrieval Quality (Week 5-6)

**Goal:** Measurably improve retrieval with hybrid search and reranking.

| Task | Details |
|---|---|
| Dense search | Qdrant cosine similarity (already working from Phase 2) |
| Sparse search | Qdrant BM25 sparse vectors |
| RRF fusion | `RrfMerger.java` — score = 1/(60 + rank) per list |
| Reranking | `RerankingService` using Cohere Rerank API |
| Conversational memory | Redis `MessageWindowChatMemory` (last 20 turns) |
| Query rewriting | LLM reformulates follow-up questions before retrieval |
| Metadata filters | Filter by `documentId`, `department`, `dateRange` |
| Debug endpoint | `GET /api/v1/retrieval/test` — returns raw chunks, no LLM |
| Metrics | Micrometer: `rag.retrieval.latency`, `rag.retrieval.chunk_count` |

**Milestone:** Retrieval F1 score improves over naive vector search on 100 test questions.

---

### Phase 4 — Generation & Streaming (Week 7-8)

**Goal:** Production-grade generation with SSE streaming and semantic caching.

| Task | Details |
|---|---|
| System prompt | `rag-system-prompt.txt` — citation format, no-hallucination rules |
| SSE streaming | `StreamingChatLanguageModel` → `Flux<ServerSentEvent<String>>` |
| Semantic cache | Redis: embed question → cache hit if cosine > 0.97, TTL 24h |
| Input moderation | OpenAI Moderation API before generation |
| Structured output | `JsonSchemaResponseFormat` for API consumers |
| Context budgeting | Allocate tokens: system / history / chunks / answer |

**Milestone:** Token-by-token streaming answer in < 2s P50 with source citations.

---

### Phase 5 — Production Hardening (Week 9-12)

**Goal:** Security, observability, resilience, and load testing.

| Task | Details |
|---|---|
| JWT auth | Spring Security on all `/api/v1/**` |
| Rate limiting | Bucket4j + Redis |
| Multi-tenancy | Per-tenant Qdrant collections: `{tenantId}_documents` |
| Circuit breaker | Resilience4j on OpenAI calls with DJL local fallback |
| Observability | Prometheus metrics + Grafana dashboards |
| Distributed tracing | OpenTelemetry + OTLP exporter |
| Structured logging | Logback JSON appender (Logstash encoder) |
| Load testing | Gatling: ramp 10 → 200 concurrent users |
| Docker Compose | Full stack: Qdrant + PG + Redis + API + Prometheus + Grafana |

**Milestone:** 200 concurrent users at P99 < 5s, CI pipeline green, all secrets in env.

---

## Key RAG Prompts

### System Prompt (rag-system-prompt.txt)

```
You are a helpful assistant that answers questions based strictly on the provided context documents.

Rules:
1. Only use information from the context below. Do not use prior knowledge.
2. If the context does not contain enough information, say: "I don't have enough information in the provided documents to answer this question."
3. Always cite sources as [Source: <document_name>, Page: <page_number>].
4. Be concise and accurate. Do not speculate.

Context:
{context}
```

### Query Rewriting Prompt

```
Given a user question in a multi-turn conversation, rewrite it as a standalone search query
that captures the full information need (resolve pronouns, add context from history).
Output ONLY the rewritten query. No explanation.

Chat History: {history}
User Question: {question}
Standalone Query:
```

### No-Hallucination Prompt (compliance use)

```
CRITICAL: Only state facts explicitly present in the context. No inference or speculation.
If not found: "This information is not present in the provided documents."

Format every response as:
FINDING: [your answer]
SOURCE: [document name], verbatim: "[exact quote]"

Context: {context}
Query: {question}
```

---

## Database Schema

### documents table
```sql
CREATE TABLE documents (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       VARCHAR(100) NOT NULL,
    file_name       VARCHAR(500) NOT NULL,
    content_hash    VARCHAR(64) UNIQUE NOT NULL,  -- SHA-256 for dedup
    status          VARCHAR(50) NOT NULL DEFAULT 'UPLOADED',
    error_message   TEXT,
    metadata        JSONB,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    indexed_at      TIMESTAMPTZ
);
```

### document_chunks table
```sql
CREATE TABLE document_chunks (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id   UUID NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    chunk_index   INTEGER NOT NULL,
    content       TEXT NOT NULL,
    token_count   INTEGER,
    page_number   INTEGER,
    qdrant_id     VARCHAR(100)   -- vector ID in Qdrant
);
```

### conversations table
```sql
CREATE TABLE conversations (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id  VARCHAR(200) UNIQUE NOT NULL,
    tenant_id   VARCHAR(100) NOT NULL,
    user_id     VARCHAR(200),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
```

---

## Docker Compose (Infrastructure)

```bash
# Start all infrastructure
docker compose up -d qdrant postgres redis

# Start full stack
docker compose up -d

# Services:
# Qdrant:    http://localhost:6333 (REST), localhost:6334 (gRPC)
# Postgres:  localhost:5432
# Redis:     localhost:6379
# API:       http://localhost:8080
# Grafana:   http://localhost:3000
# Prometheus:http://localhost:9090
```

---

## Environment Variables

```bash
# .env (copy from .env.example)
OPENAI_API_KEY=sk-...
DB_PASSWORD=your_db_password
REDIS_PASSWORD=your_redis_password
JWT_SECRET=your_256bit_secret
GRAFANA_PASSWORD=admin
COHERE_API_KEY=...  # optional, for reranking
```

---

## API Endpoints

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/v1/chat` | Synchronous chat |
| `POST` | `/api/v1/chat/stream` | SSE streaming chat |
| `POST` | `/api/v1/documents/upload` | Upload + ingest a document |
| `GET` | `/api/v1/documents/{id}/status` | Check ingestion status |
| `GET` | `/api/v1/retrieval/test` | Debug: raw chunk retrieval |
| `GET` | `/actuator/health` | Health check |
| `GET` | `/actuator/prometheus` | Prometheus metrics |

---

## Must-Read Papers

1. Lewis et al. (2020) — *Retrieval-Augmented Generation for Knowledge-Intensive NLP Tasks* (the original)
2. Gao et al. (2022) — *HyDE: Precise Zero-Shot Dense Retrieval without Relevance Labels*
3. Es et al. (2023) — *RAGAS: Automated Evaluation of Retrieval Augmented Generation*
4. Microsoft (2024) — *From Local to Global: A Graph RAG Approach*
5. Yan et al. (2024) — *Corrective Retrieval Augmented Generation (CRAG)*

---

## Quick Start (Phase 1)

```bash
# 1. Start Qdrant
docker run -p 6333:6333 -p 6334:6334 qdrant/qdrant:v1.9.2

# 2. Copy environment
cp .env.example .env
# Edit .env and add your OPENAI_API_KEY

# 3. Run the API
cd rag-api
./mvnw spring-boot:run

# 4. Upload a document
curl -X POST http://localhost:8080/api/v1/documents/upload \
  -H "Authorization: Bearer <token>" \
  -F "file=@your-document.pdf"

# 5. Chat with it
curl -X POST http://localhost:8080/api/v1/chat \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer <token>" \
  -d '{"message": "What is this document about?", "sessionId": "session-1"}'
```
