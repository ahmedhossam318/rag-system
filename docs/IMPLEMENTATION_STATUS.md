# RAG System — Implementation Status

> Last updated: 2026-03-27
> Stack: Java 21 · Spring Boot 3.4 · LangChain4j 0.36 · Qdrant 1.9 · PostgreSQL 16 · Redis 7.2

---

## Phase Overview

| Phase | Name | Status |
|-------|------|--------|
| 1 | Basic RAG Pipeline | ✅ COMPLETE |
| 2 | Async Ingestion + Document Tracking | 🔧 STUB |
| 3 | Hybrid Search + Reranking + Query Rewriting | 🔧 STUB |
| 4 | Streaming + Semantic Cache | 🔧 STUB |
| 5 | JWT Security + Rate Limiting + Resilience | 🔧 STUB |

---

## Module Status Table

| Class | Status | Phase | Notes |
|-------|--------|-------|-------|
| `DocumentIngestionService` | 🔧 STUB | 2 | Synchronous only; no SHA-256 dedup, no DB tracking, no @Async |
| `AsyncConfig` | ❌ MISSING | 2 | File does not exist; virtual-thread ThreadPoolTaskExecutor needed |
| `V4__add_document_timing_fields.sql` | ❌ MISSING | 2 | `processing_started_at` and `processing_duration_ms` columns absent |
| `Document.java` | 🔧 PARTIAL | 2 | Missing `processingStartedAt` and `processingDurationMs` JPA fields |
| `DocumentController` | 🔧 PARTIAL | 2 | `GET /documents/{id}/status` endpoint not implemented |
| `IngestResponse` | 🔧 PARTIAL | 2 | Missing `documentId` field; still returns `200` instead of `202` |
| `application.yml` | 🔧 PARTIAL | 2–5 | Missing: datasource, redis, task, JWT, Resilience4j, Cohere, streaming blocks |
| `HybridSearchService` | 🔧 STUB | 3 | Dense leg works; sparse BM25 leg is commented-out TODO |
| `RerankingService` | 🔧 STUB | 3 | Identity pass-through; Cohere API not called |
| `QueryRewriter` | ❌ MISSING | 3 | `@AiService` interface does not exist |
| `query-rewriter-prompt.txt` | ❌ MISSING | 3 | Prompt resource file does not exist |
| `RetrievalController` | ❌ MISSING | 3 | `GET /retrieval/test` debug endpoint does not exist |
| `MetadataFilter` | ❌ MISSING | 3 | Record for filter parameters does not exist |
| `QdrantCollectionInitializer` | 🔧 PARTIAL | 3 | Dense-only collection; sparse vector config missing |
| `RagChatService` | 🔧 STUB | 3–4 | Phase 3/4 pipeline lines commented out |
| `StreamingChatService` | 🔧 PARTIAL | 4 | Fully coded but `StreamingChatLanguageModel` bean absent from `LangChain4jConfig` |
| `ChatController` | 🔧 PARTIAL | 4 | `POST /chat/stream` SSE endpoint not wired |
| `SemanticCacheService` | 🔧 STUB | 4 | Exact-match Redis only; embedding-based similarity scan not implemented |
| `LangChain4jConfig` | 🔧 PARTIAL | 4 | Missing `StreamingChatLanguageModel` bean; missing local embedding fallback bean |
| `SecurityConfig` | 🔧 STUB | 5 | `anyRequest().permitAll()` — no real JWT enforcement |
| `JwtProperties` | ❌ MISSING | 5 | `@ConfigurationProperties` class does not exist |
| `JwtTokenProvider` | ❌ MISSING | 5 | JWT sign/verify/validate utility does not exist |
| `JwtAuthenticationFilter` | ❌ MISSING | 5 | `OncePerRequestFilter` for Bearer tokens does not exist |
| `RateLimitingConfig` | ❌ MISSING | 5 | Bucket4j rate limiter does not exist |
| `EmbeddingService` | 🔧 PARTIAL | 5 | Resilience4j on classpath but zero `@CircuitBreaker`/`@Retry` annotations applied |
| `pom.xml` | 🔧 PARTIAL | 3,5 | Missing: `langchain4j-cohere`, `langchain4j-embeddings-all-minilm-l6-v2`, `bucket4j-core`, `bucket4j-redis` |

**Legend:** ✅ Complete · 🔧 Partial/Stub · ❌ Missing

---

## Phase Checklists

### Phase 1 — Basic RAG Pipeline ✅

- [x] Apache Tika document parsing (PDF, DOCX, HTML, TXT)
- [x] LangChain4j `DocumentSplitters.recursive(512, 50)` chunking
- [x] `text-embedding-3-small` via OpenAI API
- [x] Qdrant collection auto-initialisation on startup
- [x] Dense cosine similarity retrieval (top-5, min score 0.5)
- [x] `RagAssistant` @AiService with system prompt + chat memory (20 msgs)
- [x] `POST /api/v1/chat` endpoint
- [x] `POST /api/v1/documents/upload` multipart endpoint
- [x] `POST /api/v1/documents/ingest-path` path endpoint
- [x] Global exception handler with RFC 9457 `ProblemDetail`
- [x] Flyway V1–V3 migrations (documents, chunks, conversations tables)
- [x] Docker Compose: Qdrant always, PostgreSQL+Redis+app on `full` profile
- [x] Prometheus + Grafana on `observability` profile
- [x] Swagger UI at `/swagger-ui.html`
- [x] Unit tests: `ChunkingServiceTest`, `RetrievalServiceTest`
- [x] Integration tests: `DocumentIngestionIntegrationTest` (Testcontainers Qdrant)

### Phase 2 — Async Ingestion + Document Tracking 🔧

- [ ] `V4__add_document_timing_fields.sql` — timing columns on `documents`
- [ ] `Document.java` — add `processingStartedAt`, `processingDurationMs` fields
- [ ] `AsyncConfig.java` — `@EnableAsync` + virtual-thread `ThreadPoolTaskExecutor`
- [ ] `application.yml` — datasource, JPA, Flyway, Redis, task.execution blocks
- [ ] `DocumentIngestionService` — async `@Async("ingestionExecutor")` pipeline with SHA-256 dedup
- [ ] `DocumentIngestionService` — staged status updates: `PARSING → CHUNKING → EMBEDDING → INDEXING → INDEXED / FAILED`
- [ ] `IngestResponse` — add `documentId` field; controller returns `202 Accepted`
- [ ] `DocumentController` — `GET /api/v1/documents/{id}/status` endpoint

### Phase 3 — Hybrid Search + Reranking + Query Rewriting 🔧

- [ ] `pom.xml` — add `langchain4j-cohere` and `langchain4j-embeddings-all-minilm-l6-v2`
- [ ] `MetadataFilter.java` — Java 21 record for filter parameters
- [ ] `QdrantCollectionInitializer` — named vector config: dense `"text"` + sparse `"text-sparse"`
- [ ] `HybridSearchService` — sparse BM25 leg via `QdrantClient` gRPC `SparseVector`
- [ ] `HybridSearchService` — wire `MetadataFilter` → Qdrant `Filter` conditions
- [ ] `RerankingService` — Cohere Rerank API with `@CircuitBreaker(name="cohere")` fallback
- [ ] `query-rewriter-prompt.txt` — standalone query rewrite prompt resource
- [ ] `QueryRewriter.java` — `@AiService` interface with `@SystemMessage(fromResource=...)`
- [ ] `RetrievalController.java` — `GET /api/v1/retrieval/test?query=&topK=5&hybrid=false`
- [ ] `RagChatService` — uncomment Phase 3 pipeline: rewrite → hybrid → rerank → context
- [ ] `LangChain4jConfig` — replace `EmbeddingStoreContentRetriever` with `HybridSearchService`-backed custom `ContentRetriever`
- [ ] `application.yml` — add `cohere.api-key`, `retrieval.*` blocks

### Phase 4 — Streaming + Semantic Cache 🔧

- [ ] `LangChain4jConfig` — add `StreamingChatLanguageModel` bean (`OpenAiStreamingChatModel`)
- [ ] `LangChain4jConfig` — add `@ConditionalOnProperty` local embedding fallback bean
- [ ] `ChatController` — `POST /api/v1/chat/stream` returning `Flux<ServerSentEvent<String>>`
- [ ] `SemanticCacheService.get()` — embed question → Redis ZSET scan → cosine similarity ≥ 0.97
- [ ] `SemanticCacheService.put()` — store `float[]` + answer; trim ZSET to 1000; 24h TTL
- [ ] `RagChatService` — uncomment Phase 4 cache check + cache store
- [ ] `application.yml` — add streaming, cache.semantic, embedding.local blocks

### Phase 5 — JWT Security + Rate Limiting + Resilience 🔧

- [ ] `JwtProperties.java` — `@ConfigurationProperties("jwt")`: secret, expiry, issuer
- [ ] `JwtTokenProvider.java` — `generateToken()`, `parseToken()`, `isValid()` via jjwt HMAC-SHA256
- [ ] `JwtAuthenticationFilter.java` — `OncePerRequestFilter` extracting `Authorization: Bearer`
- [ ] `SecurityConfig.java` — protect `/api/v1/**`; open health + swagger; add JWT filter
- [ ] `pom.xml` — add `bucket4j-core:8.10.1` and `bucket4j-redis:8.10.1`
- [ ] `RateLimitingConfig.java` — Bucket4j `ProxyManager<String>` + 60 req/min `BucketConfiguration`; `RateLimitingFilter` returning `429`
- [ ] `EmbeddingService` — `@CircuitBreaker(name="openai")` + `@Retry(name="openai")` on `embed()` and `embedAll()`
- [ ] `application.yml` — add JWT, rate-limiting, Resilience4j circuit-breaker/retry blocks

---

## Architecture Diagram

```
┌─────────────────────────────────────────────────────────────────────┐
│                        HTTP Clients                                  │
└────────────────────────────┬────────────────────────────────────────┘
                             │
              ┌──────────────▼──────────────┐
              │   JwtAuthenticationFilter    │  Phase 5 ❌
              │   RateLimitingFilter         │  Phase 5 ❌
              └──────────────┬──────────────┘
                             │
         ┌───────────────────┼───────────────────┐
         │                   │                   │
┌────────▼────────┐ ┌────────▼────────┐ ┌────────▼────────┐
│  ChatController  │ │DocumentController│ │RetrievalController│
│  POST /chat  ✅  │ │ POST /upload ✅  │ │ GET /test   ❌   │
│  POST /stream ❌ │ │ GET /{id}/status │ │                  │
└────────┬────────┘ │         ❌        │ └────────┬────────┘
         │          └────────┬──────────┘          │
         │                   │                     │
┌────────▼──────────────┐    │          ┌──────────▼──────────┐
│    RagChatService      │    │          │   HybridSearchService│
│  cache check    ❌     │    │          │   dense leg    ✅    │
│  query rewrite  ❌     │    │          │   sparse leg   ❌    │
│  hybrid search  ❌     │    │          │   RRF merge    ✅    │
│  reranking      ❌     │    │          └──────────┬──────────┘
│  RagAssistant   ✅     │    │                     │
└────────┬───────────────┘   │          ┌──────────▼──────────┐
         │                   │          │   RerankingService   │
┌────────▼──────────────┐    │          │   Cohere API    ❌   │
│  SemanticCacheService  │    │          │   pass-through  ✅   │
│  exact-match    ✅     │    │          └──────────────────────┘
│  semantic scan  ❌     │    │
└────────────────────────┘   │
                             │
              ┌──────────────▼──────────────┐
              │   DocumentIngestionService   │
              │   sync (Phase 1)   ✅        │
              │   async pipeline   ❌        │
              │   SHA-256 dedup    ❌        │
              └──────────────┬──────────────┘
                             │
         ┌───────────────────┼───────────────────┐
         │                   │                   │
┌────────▼──────────┐ ┌──────▼──────────┐ ┌──────▼──────────┐
│  EmbeddingService  │ │  Qdrant Store   │ │  PostgreSQL      │
│  @CircuitBreaker   │ │  dense   ✅     │ │  doc tracking    │
│         ❌         │ │  sparse  ❌     │ │  Phase 2  ❌     │
└───────────────────┘ └─────────────────┘ └──────────────────┘
```

---

## What Works Today (Phase 1)

### Upload a document
```bash
curl -X POST http://localhost:8080/api/v1/documents/upload \
  -F "file=@/path/to/document.pdf"
# Returns: { "fileName": "document.pdf", "chunksIngested": 12, "status": "INDEXED" }
```

### Chat with the RAG system
```bash
curl -X POST http://localhost:8080/api/v1/chat \
  -H "Content-Type: application/json" \
  -d '{"message": "What is the main topic of the document?", "sessionId": "user-123"}'
# Returns: { "answer": "...", "sessionId": "user-123", "timestamp": "..." }
```

### Health check
```bash
curl http://localhost:8080/api/v1/health
```

### Swagger UI
Open `http://localhost:8080/swagger-ui.html` in browser.

### Start infrastructure
```bash
# Qdrant only (minimum for Phase 1)
docker compose up -d

# + PostgreSQL + Redis (needed for Phase 2+)
docker compose --profile full up -d

# + Prometheus + Grafana
docker compose --profile full --profile observability up -d
```

---

## Next Steps by Phase

### Phase 2 — Async Ingestion
```bash
docker compose --profile full up -d

export OPENAI_API_KEY=sk-...
export DB_PASSWORD=postgres
export REDIS_PASSWORD=redis

cd rag-api && mvn spring-boot:run -Dspring-boot.run.profiles=dev

# Upload — expect 202 Accepted with documentId
curl -X POST http://localhost:8080/api/v1/documents/upload \
  -F "file=@/path/to/doc.pdf"

# Poll status — expect { "status": "INDEXED" }
curl http://localhost:8080/api/v1/documents/{documentId}/status
```

### Phase 3 — Hybrid Search
```bash
export COHERE_API_KEY=...

# Debug endpoint — expect chunks from dense + sparse legs
curl "http://localhost:8080/api/v1/retrieval/test?query=What+is+RAG&hybrid=true&topK=5"
```

### Phase 4 — Streaming + Cache
```bash
# SSE streaming — expect stream of token events
curl -X POST http://localhost:8080/api/v1/chat/stream \
  -H "Content-Type: application/json" \
  -d '{"message": "Explain the system", "sessionId": "s1"}' \
  --no-buffer
```

### Phase 5 — Security
```bash
export JWT_SECRET=your-256-bit-secret-here

# Expect 401 without token
curl -X POST http://localhost:8080/api/v1/chat \
  -H "Content-Type: application/json" \
  -d '{"message": "hello", "sessionId": "s1"}'

# Expect 429 after 60 requests/minute
for i in {1..62}; do
  curl -s -o /dev/null -w "%{http_code}\n" \
    -H "Authorization: Bearer $TOKEN" \
    http://localhost:8080/api/v1/health
done
```

---

## Implementation Order Reference

Steps must be executed in this order due to compile-time dependencies:

1. **Step 1** — V4 Flyway migration + `Document.java` timing fields
2. **Step 2** — `AsyncConfig.java` + `application.yml` datasource/redis/task blocks
3. **Step 3** — Async `DocumentIngestionService` + `DocumentController` status endpoint + `IngestResponse.documentId`
4. **Step 4** — `MetadataFilter`, sparse `QdrantCollectionInitializer`, `HybridSearchService` sparse leg, `RerankingService` Cohere, pom.xml Cohere dependency
5. **Step 5** — `QueryRewriter` @AiService + `query-rewriter-prompt.txt` + `RetrievalController`
6. **Step 6** — Wire `RagChatService` Phase 3 pipeline
7. **Step 7** — `StreamingChatLanguageModel` bean + `ChatController /stream` + `SemanticCacheService` semantic scan
8. **Step 8** — `JwtProperties` + `JwtTokenProvider` + `JwtAuthenticationFilter` + `SecurityConfig`
9. **Step 9** — `RateLimitingConfig` + `EmbeddingService` Resilience4j + pom.xml Bucket4j
