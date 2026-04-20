# Plan: Implement Phase 2–5 Modules + New IMPLEMENTATION_STATUS.md

## Context
Phase 1 of the RAG system is complete and working (upload → embed → Qdrant → chat).
All Phase 2–5 class files exist on disk but are stubs, pass-throughs, or have TODO comments.
This plan fills them in with real implementations and adds a new status README.

---

## What Is Stub / Missing Today

| Area | File | Problem |
|---|---|---|
| Async ingestion | `DocumentIngestionService.java` | Synchronous only, no DB tracking, no SHA-256 dedup |
| Async config | — | `AsyncConfig.java` does not exist |
| Flyway V4 | — | `V4__add_document_timing_fields.sql` does not exist |
| Document entity | `Document.java` | Missing `processingStartedAt`, `processingDurationMs` fields |
| Status endpoint | `DocumentController.java` | `GET /api/v1/documents/{id}/status` not wired |
| IngestResponse | `IngestResponse.java` | Missing `documentId` field |
| application.yml | `application.yml` | Missing `datasource`, `data.redis`, `task`, Cohere, JWT, Resilience4j, streaming blocks |
| Hybrid search | `HybridSearchService.java` | Sparse BM25 leg is a commented-out TODO |
| Reranking | `RerankingService.java` | Identity pass-through only |
| Query rewriting | — | `QueryRewriter.java` @AiService does not exist |
| Retrieval debug | — | `RetrievalController.java` does not exist |
| Metadata filter | — | `MetadataFilter.java` does not exist |
| RagChatService | `RagChatService.java` | Phase 3+4 lines (query rewrite, hybrid, rerank, cache) commented out |
| Streaming | `StreamingChatService.java` | Fully coded but `StreamingChatLanguageModel` bean not in `LangChain4jConfig.java`, no endpoint in `ChatController.java` |
| Semantic cache | `SemanticCacheService.java` | Exact-match only; semantic embedding scan not implemented |
| JWT security | `SecurityConfig.java` | Permit-all stub; `JwtProperties/TokenProvider/AuthFilter` do not exist |
| Rate limiting | — | `RateLimitingConfig.java` does not exist |
| Resilience4j | `EmbeddingService.java` | Dependency present but zero `@CircuitBreaker`/`@Retry` annotations applied |
| Sparse indexing | `QdrantCollectionInitializer.java` | Creates dense-only collection; sparse vector config missing |
| Cohere dependency | `pom.xml` | `langchain4j-cohere` not in pom |
| Bucket4j dependency | `pom.xml` | `bucket4j-core` + `bucket4j-redis` not in pom |
| IMPLEMENTATION_STATUS.md | — | Does not exist |

---

## Implementation Order (strict dependency order)

### Step 1 — Database Foundation (Phase 2)
**Files:**
- CREATE `rag-api/src/main/resources/db/migration/V4__add_document_timing_fields.sql`
  - Adds `processing_started_at TIMESTAMPTZ` and `processing_duration_ms BIGINT` to `documents`
- MODIFY `rag-api/src/main/java/com/rag/system/domain/model/Document.java`
  - Add `processingStartedAt` and `processingDurationMs` fields with `@Column`

### Step 2 — Async Infrastructure (Phase 2)
**Files:**
- CREATE `rag-api/src/main/java/com/rag/system/config/AsyncConfig.java`
  - `@Configuration @EnableAsync`
  - Bean `ingestionExecutor` — `ThreadPoolTaskExecutor` backed by `Thread.ofVirtual().factory()`
  - core=4, max=20, queue=100, prefix="ingestion-", `CallerRunsPolicy`
  - Wire `ExecutorServiceMetrics.monitor()` for Micrometer
  - Implement `AsyncUncaughtExceptionHandler` for logging
- MODIFY `rag-api/src/main/resources/application.yml`
  - Add `spring.datasource` (PostgreSQL), `spring.jpa`, `spring.flyway`, `spring.data.redis`, `spring.task.execution` blocks

### Step 3 — Async Ingestion Pipeline (Phase 2, depends on Steps 1–2)
**Files:**
- MODIFY `rag-api/src/main/java/com/rag/system/api/dto/IngestResponse.java`
  - Add `documentId UUID` field; change default status to `"ACCEPTED"`
- MODIFY `rag-api/src/main/java/com/rag/system/service/ingestion/DocumentIngestionService.java`
  - Inject `DocumentRepository`, `DocumentChunkingService`, `EmbeddingService`, `QdrantVectorStoreAdapter`
  - Add `@Async("ingestionExecutor")` — return `CompletableFuture<Void>`
  - Add SHA-256 dedup via `ChunkingUtils.sha256()` + `documentRepository.existsByContentHash()`
  - Staged pipeline with status updates: `PARSING → CHUNKING → EMBEDDING → INDEXING → INDEXED`
  - Set `processingStartedAt`, `processingDurationMs`, `indexedAt` on the `Document` entity
  - Catch all exceptions → set `FAILED` + `errorMessage`
  - Add `@CircuitBreaker(name="openai") @Retry(name="openai")` on the embedding step
- MODIFY `rag-api/src/main/java/com/rag/system/api/controller/DocumentController.java`
  - `upload()`: create + persist `Document` entity before dispatching async, return `202 Accepted` + `documentId`
  - Add `GET /api/v1/documents/{id}/status` endpoint → map `Document` to `DocumentStatusResponse`

### Step 4 — Retrieval Infrastructure (Phase 3, parallel with Steps 1–3)
**Files:**
- MODIFY `rag-api/pom.xml`
  - Add `dev.langchain4j:langchain4j-cohere` (managed by LangChain4j BOM)
  - Add `dev.langchain4j:langchain4j-embeddings-all-minilm-l6-v2` (test + prod fallback)
- CREATE `rag-api/src/main/java/com/rag/system/service/retrieval/MetadataFilter.java`
  - Java 21 record: `(UUID documentId, String department, Instant dateFrom, Instant dateTo)`
  - Static factory `MetadataFilter.none()`; `boolean hasFilters()` helper
- MODIFY `rag-api/src/main/java/com/rag/system/config/QdrantCollectionInitializer.java`
  - Update `createCollectionAsync()` to use named vector config: dense `"text"` (size=1536, Cosine) + sparse `"text-sparse"` (IDF modifier for BM25)
  - **Note:** Existing collections must be recreated if already initialised with unnamed vectors
- MODIFY `rag-api/src/main/java/com/rag/system/service/retrieval/HybridSearchService.java`
  - Inject `QdrantClient` (raw gRPC client)
  - Implement `sparseSearch()`: tokenize query into `SparseVector(indices, values)` using word-frequency TF weights, call `QdrantClient.searchAsync()` with `NamedSparseVectors`
  - Wire `sparseMatches` into existing `rrfMerge()`
  - Add `MetadataFilter` parameter → translate to Qdrant `Filter` conditions
- MODIFY `rag-api/src/main/java/com/rag/system/service/retrieval/RerankingService.java`
  - Inject `@Value("${cohere.api-key:}") String cohereApiKey`
  - If blank: keep existing truncation (pass-through fallback)
  - If set: build `CohereRerank` from `langchain4j-cohere`, call `.rerank(query, candidates, topN)`
  - Add `@CircuitBreaker(name="cohere")` to protect against outages
- MODIFY `rag-api/src/main/resources/application.yml`
  - Add `cohere.api-key`, `retrieval.*` (top-k, min-score, hybrid weights, rrf.k) blocks

### Step 5 — Query Rewriting & Debug Endpoint (Phase 3, depends on Step 4)
**Files:**
- CREATE `rag-api/src/main/resources/prompts/query-rewriter-prompt.txt`
  - Instructs LLM to rewrite ambiguous follow-up questions into standalone search queries; output query text only
- CREATE `rag-api/src/main/java/com/rag/system/aiservice/QueryRewriter.java`
  - `@AiService` interface with `rewrite(@V("history") String history, @V("question") String question)`
  - `@SystemMessage(fromResource = "prompts/query-rewriter-prompt.txt")`
- CREATE `rag-api/src/main/java/com/rag/system/api/controller/RetrievalController.java`
  - `GET /api/v1/retrieval/test?query=&topK=5&hybrid=false`
  - Returns `List<ChunkDebugResponse>` (inline record: `text`, `metadata` map)
  - Toggle between `RetrievalService` (dense) and `HybridSearchService` via `?hybrid=true`

### Step 6 — Wire Phase 3 into RagChatService (depends on Steps 4–5)
**Files:**
- MODIFY `rag-api/src/main/java/com/rag/system/service/generation/RagChatService.java`
  - Inject `QueryRewriter`, `HybridSearchService`, `RerankingService`, `PromptBuilderService`
  - Pipeline: cache check → rewrite query → hybrid search (top-20) → rerank (top-5) → build context → call `RagAssistant` with injected context
  - **Key pattern:** Replace double-retrieval by creating a custom `ContentRetriever` bean in `LangChain4jConfig` backed by `HybridSearchService`, OR inject context into user message via `PromptBuilderService.buildContext()` before passing to `RagAssistant`

### Step 7 — Streaming + Semantic Cache (Phase 4, depends on Step 6)
**Files:**
- MODIFY `rag-api/src/main/java/com/rag/system/config/LangChain4jConfig.java`
  - Add `StreamingChatLanguageModel` bean: `OpenAiStreamingChatModel.builder()...build()`
  - Add `@ConditionalOnProperty(name="embedding.local.enabled", havingValue="true")` fallback bean for `EmbeddingModel` using `AllMiniLmL6V2EmbeddingModel` (DJL ONNX)
- MODIFY `rag-api/src/main/java/com/rag/system/api/controller/ChatController.java`
  - Add `POST /api/v1/chat/stream` endpoint returning `Flux<ServerSentEvent<String>>`
  - Inject `StreamingChatService`
- MODIFY `rag-api/src/main/java/com/rag/system/infrastructure/cache/SemanticCacheService.java`
  - `get()`: embed question → fetch last-1000 entries from Redis ZSET `rag:cache:index` → compare cosine similarity against stored float[] embeddings → return cached answer if similarity > 0.97
  - `put()`: store `float[]` embedding under `rag:cache:emb:{hash}`, answer under `rag:cache:ans:{hash}`, add entry to ZSET, trim ZSET to 1000, both with 24h TTL
- MODIFY `rag-api/src/main/java/com/rag/system/service/generation/RagChatService.java`
  - Uncomment Phase 4 cache check (before generation) and cache store (after generation)
- MODIFY `rag-api/src/main/resources/application.yml`
  - Add `langchain4j.open-ai.streaming-chat-model.*`, `cache.semantic.*`, `embedding.local.*` blocks

### Step 8 — JWT Security (Phase 5)
**Files:**
- CREATE `rag-api/src/main/java/com/rag/system/config/JwtProperties.java`
  - `@ConfigurationProperties("jwt")` — `secret`, `expiry` (Duration), `issuer`
- CREATE `rag-api/src/main/java/com/rag/system/config/security/JwtTokenProvider.java`
  - `generateToken(subject, claims)` using `jjwt` HMAC-SHA256
  - `parseToken(token)` → `Claims`
  - `isValid(token)` → boolean
- CREATE `rag-api/src/main/java/com/rag/system/config/security/JwtAuthenticationFilter.java`
  - `OncePerRequestFilter` — extract `Authorization: Bearer <token>`, validate, set `SecurityContext`
- MODIFY `rag-api/src/main/java/com/rag/system/config/SecurityConfig.java`
  - Replace `anyRequest().permitAll()` with: permit `/actuator/health`, `/v3/api-docs/**`, `/swagger-ui/**`; authenticate `/api/v1/**`
  - Add `JwtAuthenticationFilter` before `UsernamePasswordAuthenticationFilter`
- MODIFY `rag-api/src/main/resources/application.yml`
  - Add `jwt.secret` (bound from `${JWT_SECRET}`), `jwt.expiry`, `jwt.issuer`

### Step 9 — Rate Limiting & Resilience (Phase 5, depends on Step 8)
**Files:**
- MODIFY `rag-api/pom.xml`
  - Add `com.bucket4j:bucket4j-core:8.10.1` and `com.bucket4j:bucket4j-redis:8.10.1`
- CREATE `rag-api/src/main/java/com/rag/system/config/RateLimitingConfig.java`
  - `ProxyManager<String>` bean using Bucket4j Lettuce/Redis integration
  - `BucketConfiguration` bean: capacity=`${rate-limiting.requests-per-minute:60}`, refill=greedy per minute
  - `RateLimitingFilter` `@Component` (servlet filter): extract subject from `SecurityContext`, bucket key = subject or IP, return `429 Too Many Requests` on limit exceeded
- MODIFY `rag-api/src/main/java/com/rag/system/service/ingestion/EmbeddingService.java`
  - Add `@CircuitBreaker(name="openai", fallbackMethod="embedFallback")` and `@Retry(name="openai")` to `embed()` and `embedAll()`
  - `embedFallback()` throws `EmbeddingException` with clear message
- MODIFY `rag-api/src/main/resources/application.yml`
  - Add `rate-limiting.*`, `resilience4j.circuitbreaker.*`, `resilience4j.retry.*` blocks

### Step 10 — IMPLEMENTATION_STATUS.md (final, no code dependencies)
**File:**
- CREATE `D:/projects/RAG system/docs/IMPLEMENTATION_STATUS.md`
  - Section 1: Header with current phase status summary
  - Section 2: Module status table (Class | Status | Phase | Notes) — DONE / PARTIAL / STUB / TODO
  - Section 3: Phase-by-phase checklist with checkboxes
  - Section 4: ASCII architecture diagram showing each component's current status
  - Section 5: "What works today" — working endpoints and curl examples
  - Section 6: "Next steps" guide per phase with docker compose commands

---

## New Dependencies to Add to pom.xml

```xml
<!-- Phase 3 -->
<dependency>
    <groupId>dev.langchain4j</groupId>
    <artifactId>langchain4j-cohere</artifactId>
    <!-- managed by langchain4j-bom 0.36.0 -->
</dependency>
<dependency>
    <groupId>dev.langchain4j</groupId>
    <artifactId>langchain4j-embeddings-all-minilm-l6-v2</artifactId>
    <!-- managed by langchain4j-bom 0.36.0 -->
</dependency>

<!-- Phase 5 -->
<dependency>
    <groupId>com.bucket4j</groupId>
    <artifactId>bucket4j-core</artifactId>
    <version>8.10.1</version>
</dependency>
<dependency>
    <groupId>com.bucket4j</groupId>
    <artifactId>bucket4j-redis</artifactId>
    <version>8.10.1</version>
</dependency>
```

Already present (no additions needed): `resilience4j-spring-boot3`, `jjwt-*`, `micrometer-registry-prometheus`

---

## Key Architectural Decisions

1. **Double-retrieval fix (Phase 3):** Replace `EmbeddingStoreContentRetriever` bean in `LangChain4jConfig` with a custom `ContentRetriever` implementation that delegates to `HybridSearchService`. This means `RagAssistant` automatically gets hybrid retrieval without code changes to the `@AiService` interface.

2. **Sparse vector init:** `QdrantCollectionInitializer` must switch from unnamed vector config to `VectorsConfig` with named vectors (`"text"` dense + `"text-sparse"` sparse). Breaking change for existing collections — document this clearly.

3. **Async return type:** `DocumentIngestionService.ingestFile()` becomes `CompletableFuture<Void>`. `DocumentController.upload()` returns `ResponseEntity<IngestResponse>` with HTTP `202 Accepted`.

4. **Semantic cache Redis layout:** Use two key spaces (`rag:cache:emb:{hash}` for float[], `rag:cache:ans:{hash}` for String) + one ZSET `rag:cache:index` (score=timestamp, member=hash) trimmed to 1000 entries. Avoids `KEYS *` scan cost.

5. **SecurityConfig open endpoints:** `/actuator/health` and `/swagger-ui/**` must remain open for Docker healthchecks and development. JWT required for all `/api/v1/**` in Phase 5.

---

## Files Summary

| Action | Count | Files |
|---|---|---|
| CREATE | 11 | `AsyncConfig`, `V4 migration`, `MetadataFilter`, `QueryRewriter`, `query-rewriter-prompt.txt`, `RetrievalController`, `JwtProperties`, `JwtTokenProvider`, `JwtAuthenticationFilter`, `RateLimitingConfig`, `docs/IMPLEMENTATION_STATUS.md` |
| MODIFY | 13 | `Document`, `IngestResponse`, `DocumentIngestionService`, `DocumentController`, `pom.xml`, `QdrantCollectionInitializer`, `HybridSearchService`, `RerankingService`, `RagChatService`, `LangChain4jConfig`, `ChatController`, `SemanticCacheService`, `EmbeddingService`, `SecurityConfig`, `application.yml` |

---

## Verification

After each step:
- `mvn compile` must pass before moving to next step
- Phase 2 done: `POST /upload` returns `202` with `documentId`; `GET /documents/{id}/status` returns `INDEXED`
- Phase 3 done: `GET /retrieval/test?query=...&hybrid=true` returns chunks from both dense + sparse legs
- Phase 4 done: `POST /chat/stream` returns SSE token stream; second identical query returns from cache
- Phase 5 done: `POST /chat` without `Authorization: Bearer` returns `401`; 61st request per minute returns `429`
- Full stack: `docker compose --profile full --profile observability up -d` starts all 7 services healthy

---

## IMPLEMENTATION_STATUS.md — Full Draft Content

> This is the exact content that will be written to `D:/projects/RAG system/IMPLEMENTATION_STATUS.md`.

```markdown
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
│  POST /stream ❌ │ │ GET /{id}/status│ │                  │
└────────┬────────┘ │         ❌       │ └────────┬────────┘
         │          └────────┬─────────┘          │
         │                   │                    │
┌────────▼──────────────┐    │         ┌──────────▼──────────┐
│    RagChatService      │    │         │   HybridSearchService│
│  cache check    ❌     │    │         │   dense leg    ✅    │
│  query rewrite  ❌     │    │         │   sparse leg   ❌    │
│  hybrid search  ❌     │    │         │   RRF merge    ✅    │
│  reranking      ❌     │    │         └──────────┬──────────┘
│  RagAssistant   ✅     │    │                    │
└────────┬──────────────┘    │         ┌──────────▼──────────┐
         │                   │         │   RerankingService   │
┌────────▼──────────────┐    │         │   Cohere API    ❌   │
│  SemanticCacheService  │    │         │   pass-through  ✅   │
│  exact-match    ✅     │    │         └─────────────────────┘
│  semantic scan  ❌     │    │
└───────────────────────┘    │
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
┌────────▼──────┐   ┌────────▼──────┐   ┌────────▼──────┐
│  EmbeddingService│ │  Qdrant Store  │   │  PostgreSQL    │
│  @CircuitBreaker │ │  dense   ✅    │   │  doc tracking  │
│         ❌       │ │  sparse  ❌    │   │  Phase 2  ❌   │
└───────────────┘   └───────────────┘   └───────────────┘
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
Open http://localhost:8080/swagger-ui.html in browser.

### Start infrastructure only
```bash
docker compose up -d          # Qdrant only
docker compose --profile full up -d   # + PostgreSQL + Redis
docker compose --profile full --profile observability up -d  # + Prometheus + Grafana
```

---

## Next Steps by Phase

### To complete Phase 2 (Async Ingestion)
```bash
# Start full infrastructure
docker compose --profile full up -d

# Set environment
export OPENAI_API_KEY=sk-...
export DB_PASSWORD=postgres
export REDIS_PASSWORD=redis

# Run the app
cd rag-api && mvn spring-boot:run -Dspring-boot.run.profiles=dev

# Test async upload
curl -X POST http://localhost:8080/api/v1/documents/upload \
  -F "file=@/path/to/doc.pdf"
# Expect: 202 Accepted with documentId

# Poll status
curl http://localhost:8080/api/v1/documents/{documentId}/status
# Expect: { "status": "INDEXED" }
```

### To complete Phase 3 (Hybrid Search)
```bash
export COHERE_API_KEY=...

# Test hybrid retrieval debug endpoint
curl "http://localhost:8080/api/v1/retrieval/test?query=What+is+RAG&hybrid=true&topK=5"
# Expect: list of chunks from both dense + sparse legs
```

### To complete Phase 4 (Streaming + Cache)
```bash
# Test SSE streaming
curl -X POST http://localhost:8080/api/v1/chat/stream \
  -H "Content-Type: application/json" \
  -d '{"message": "Explain the system", "sessionId": "s1"}' \
  --no-buffer
# Expect: stream of data: {"token":"..."} SSE events
```

### To complete Phase 5 (Security)
```bash
export JWT_SECRET=your-256-bit-secret

# Expect 401 without token
curl -X POST http://localhost:8080/api/v1/chat \
  -H "Content-Type: application/json" \
  -d '{"message": "hello", "sessionId": "s1"}'

# Expect 429 after 60 requests/minute
for i in {1..62}; do curl -s -o /dev/null -w "%{http_code}\n" \
  -H "Authorization: Bearer $TOKEN" \
  http://localhost:8080/api/v1/health; done
```
```
