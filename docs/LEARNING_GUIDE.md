# RAG System — Complete Learning Guide

> **Who this is for:** Senior Java backend developers who have never built or used a RAG system.
> Everything is explained with analogies, diagrams, and comparisons to concepts you already know.

---

## Table of Contents

1. [The Problem — Why RAG Exists](#1-the-problem--why-rag-exists)
2. [What Is RAG?](#2-what-is-rag)
3. [The Library Story — A Complete Analogy](#3-the-library-story--a-complete-analogy)
4. [Core Concept: Embeddings](#4-core-concept-embeddings)
5. [Core Concept: Vector Databases](#5-core-concept-vector-databases)
6. [Core Concept: Semantic Similarity](#6-core-concept-semantic-similarity)
7. [Core Concept: Tokens and Context Windows](#7-core-concept-tokens-and-context-windows)
8. [Core Concept: Chunking](#8-core-concept-chunking)
9. [The Two Pipelines](#9-the-two-pipelines)
10. [Pipeline 1 — Ingestion (Indexing)](#10-pipeline-1--ingestion-indexing)
11. [Pipeline 2 — Query (Retrieval + Generation)](#11-pipeline-2--query-retrieval--generation)
12. [Our Full Architecture](#12-our-full-architecture)
13. [Component Deep Dives](#13-component-deep-dives)
    - [LangChain4j](#langchain4j)
    - [OpenAI Embeddings vs Chat Models](#openai-embeddings-vs-chat-models)
    - [Qdrant Vector Database](#qdrant-vector-database)
    - [Apache Tika](#apache-tika)
    - [Dense Search vs Sparse Search (BM25)](#dense-search-vs-sparse-search-bm25)
    - [Hybrid Search + RRF](#hybrid-search--reciprocal-rank-fusion-rrf)
    - [Reranking](#reranking)
    - [Query Rewriting](#query-rewriting)
    - [Semantic Cache](#semantic-cache)
    - [Async Ingestion Pipeline](#async-ingestion-pipeline)
    - [JWT + Security](#jwt--security)
    - [Resilience4j Circuit Breaker](#resilience4j-circuit-breaker)
    - [Bucket4j Rate Limiting](#bucket4j-rate-limiting)
14. [Why Each Technology Was Chosen](#14-why-each-technology-was-chosen)
15. [Full Request Flow — End to End](#15-full-request-flow--end-to-end)
16. [Common Pitfalls and How We Avoid Them](#16-common-pitfalls-and-how-we-avoid-them)
17. [Glossary](#17-glossary)

---

## 1. The Problem — Why RAG Exists

### What GPT-4 / ChatGPT actually is

A large language model (LLM) is a function trained on a massive snapshot of the internet.
Think of it as a developer who read every Stack Overflow post, every book, every Wikipedia page —
but **stopped reading in a specific month** (the "knowledge cutoff") and **has no internet access**.

```
┌───────────────────────────────────────────────────────────┐
│  LLM = incredibly smart developer with two limitations:    │
│                                                            │
│  1. Knowledge cutoff — doesn't know what happened after    │
│     a certain date                                         │
│                                                            │
│  2. No access to YOUR private data — doesn't know your     │
│     company's internal docs, Confluence, DB schema, etc.   │
└───────────────────────────────────────────────────────────┘
```

### The Hallucination Problem

When you ask an LLM something it doesn't know, it doesn't say "I don't know."
It **makes up a plausible-sounding answer**. This is called *hallucination*.

```java
// What you expect:
Q: "What does our OrderService.processPayment() method do?"
A: "I don't have access to your codebase."

// What you get without RAG:
A: "The processPayment method likely validates the credit card number,
    calls a payment gateway, and updates the order status to PAID."
// (Completely fabricated — sounds credible, may be wrong)
```

### The Naive Solution — Fine-tuning

One approach is *fine-tuning*: re-train the model on your private data.

**Problems:**
- Costs $10,000–$100,000+ per training run
- Takes days to weeks
- When your data changes, you re-train from scratch
- The model still hallucinates "blend" information

### The RAG Solution

Instead of teaching the model your data permanently, **look up the relevant parts at query time** and put them directly in the question.

```
Without RAG:
  "What is our refund policy?"
  → LLM invents an answer

With RAG:
  "What is our refund policy?
   [Here are the relevant paragraphs from docs/refund-policy.pdf: ...]"
  → LLM summarizes real content, cites source
```

This is RAG: **R**etrieval-**A**ugmented **G**eneration.

---

## 2. What Is RAG?

RAG is an architecture pattern with three stages:

```
┌─────────────┐    ┌──────────────┐    ┌──────────────────┐
│  RETRIEVAL  │───▶│ AUGMENTATION │───▶│    GENERATION    │
│             │    │              │    │                  │
│ Find the    │    │ Add found    │    │ LLM answers      │
│ relevant    │    │ content to   │    │ using the real   │
│ documents   │    │ the prompt   │    │ context, not     │
│ from your   │    │              │    │ imagination      │
│ knowledge   │    │              │    │                  │
│ base        │    │              │    │                  │
└─────────────┘    └──────────────┘    └──────────────────┘
```

### In Java terms

Think of it like this pattern you already know:

```java
// Without RAG — LLM answers from memory (unreliable for private data)
String answer = llm.chat("What is our deployment process?");

// With RAG — you look up the answer first, then ask the LLM to summarize it
List<Document> relevant = vectorDB.search("What is our deployment process?");
String context = formatAsContext(relevant);
String answer  = llm.chat("Context: " + context + "\nQuestion: What is our deployment process?");
```

It is essentially **dependency injection for knowledge** — instead of baking data into the model,
you inject it at runtime.

---

## 3. The Library Story — A Complete Analogy

Imagine you are a brilliant librarian in a massive library with millions of books.
A customer walks in and asks: *"What does the Kafka documentation say about consumer group rebalancing?"*

**Option A — The "fine-tuning" approach:**
You memorize the entire library. Now you can answer any question from memory.
Problem: when a new book arrives, you must re-memorize everything.

**Option B — The "RAG" approach:**
You have a *card catalog* — an index that lets you find relevant books in seconds.
1. Customer asks question
2. You search the card catalog → find 3 relevant pages
3. You read those 3 pages
4. You summarize the answer in your own words, citing the source

This is exactly what our RAG system does:

| Library concept | RAG concept |
|----------------|-------------|
| Book / Document | PDF, DOCX, TXT file |
| Page / Paragraph | Chunk (512 tokens) |
| Card catalog | Vector database (Qdrant) |
| Catalog entry | Embedding (float[] vector) |
| "Find similar topics" | Cosine similarity search |
| Librarian reading pages | LLM generating answer from context |
| Citing the source | `[Source: policy.pdf, Page 3]` |

---

## 4. Core Concept: Embeddings

This is the most important concept to understand. Everything else builds on it.

### The Problem: Computers Can't Read

Computers understand numbers, not words.
To search for *meaning*, we need to convert text to numbers.

### What an Embedding Is

An **embedding** is a list of ~1536 floating-point numbers that represents the *meaning* of a piece of text.

```
"The dog chased the cat"
        ↓  (embedding model)
[ 0.023, -0.451, 0.812, 0.003, -0.217, ... 1536 numbers total ]
```

The critical property: **similar meanings → similar number lists**.

```
"The dog chased the cat"   → [0.023, -0.451, 0.812, ...]
"A puppy ran after a kitty" → [0.025, -0.448, 0.809, ...]  ← very similar!
"Stock market closed up 2%" → [0.831, 0.112, -0.443, ...]  ← very different
```

### The Embedding Space Metaphor

Imagine a 1536-dimensional space (hard to visualize, so use 2D as analogy):

```
          Animals topic
               │
  "cat"  ●     │    ● "kitten"
               │
  "dog"  ●   ● "puppy"
               │
               │─────────────────────── Finance topic
                        ● "stock"
                        ● "bond"
                        ● "dividend"
```

Text about similar topics clusters together. Text about different topics is far apart.

### How We Use Embeddings in RAG

```
Step 1 — At index time (ingestion):
  "Our refund policy is 30 days."
          ↓
  [ 0.2, -0.3, 0.8, ... ]  ← stored in Qdrant next to the text

Step 2 — At query time:
  "How many days do I have to return a product?"
          ↓
  [ 0.19, -0.29, 0.79, ... ]  ← almost identical vector!

Step 3 — Search:
  Find stored vectors closest to the query vector → return "30 days" text
```

### The Embedding Model in This Project

We use OpenAI's `text-embedding-3-small`:
- Input: up to 8191 tokens of text
- Output: 1536-dimensional float vector
- Cost: ~$0.02 per million tokens

```java
// In EmbeddingService.java
Response<Embedding> response = embeddingModel.embed("some text");
float[] vector = response.content().vector(); // length = 1536
```

---

## 5. Core Concept: Vector Databases

A **vector database** is a database optimized for one operation: *"find the N vectors most similar to this query vector."*

### Why Not Just Use PostgreSQL?

You could store 1536-float arrays in PostgreSQL. The problem is performance:

```
Naive approach (PostgreSQL brute force):
  Query vector: [ 0.2, -0.3, 0.8, ... ]
  For each of 10 million stored vectors:
    compute cosine similarity
    keep if in top-5
  → O(N × dimensions) = very slow at scale

Vector database (Qdrant ANN):
  Uses Hierarchical Navigable Small World (HNSW) graph index
  → O(log N) approximate lookup
  → milliseconds even for 100M vectors
```

### ANN — Approximate Nearest Neighbor

The key word is **approximate**. Vector DBs trade tiny accuracy loss for massive speed gain.
Like a hash map vs a sorted array — the hash map is faster but doesn't guarantee exact ordering.

### Qdrant in This Project

```
Qdrant collection: "rag-documents"
  ├── Named vector "text"        (dense, 1536-dim, cosine similarity)
  └── Named vector "text-sparse" (sparse, BM25 keyword search)

Each stored point:
  {
    id:      "550e8400-e29b-41d4-a716-446655440000",
    vectors: {
      "text":        [ 0.2, -0.3, 0.8, ... ],  // 1536 floats
      "text-sparse": { indices: [42, 1337], values: [1.2, 0.8] }
    },
    payload: {
      "text":       "Our refund policy is 30 days from purchase.",
      "source":     "policy.pdf",
      "page":       "3",
      "documentId": "uuid-of-the-parent-document"
    }
  }
```

### HNSW Graph — Intuition

```
     Layer 2 (highway):  A ─────────────────── H
                         │                     │
     Layer 1 (roads):    A ──── C ──── F ───── H
                         │     │      │        │
     Layer 0 (streets):  A─B─C─D─E─F─G─H─I─J─K

Query: "find nearest to X"
  1. Start at top layer (A), jump to H (closer to X)
  2. Drop to layer 1, refine to F
  3. Drop to layer 0, find exact neighborhood
  → Traverses ~log(N) nodes instead of all N
```

---

## 6. Core Concept: Semantic Similarity

### Cosine Similarity

The standard way to compare two embeddings is **cosine similarity**:

```
cosine_similarity(A, B) = (A · B) / (|A| × |B|)

Result range: -1.0 to 1.0
  1.0  = identical meaning
  0.0  = unrelated
 -1.0  = opposite meaning (rare in practice)
```

In Java:

```java
// From SemanticCacheService.java
double cosineSimilarity(float[] a, float[] b) {
    double dot = 0, normA = 0, normB = 0;
    for (int i = 0; i < a.length; i++) {
        dot   += a[i] * b[i];
        normA += a[i] * a[i];
        normB += b[i] * b[i];
    }
    return dot / (Math.sqrt(normA) * Math.sqrt(normB));
}
```

### Practical Thresholds

| Score | Meaning |
|-------|---------|
| 0.95+ | Nearly identical phrasing |
| 0.85+ | Same topic, different words |
| 0.70+ | Related topics |
| < 0.50 | Probably unrelated |

In this project:
- Retrieval minimum score: `0.4` (get broad candidates for hybrid search)
- Semantic cache hit threshold: `0.97` (only serve cache if almost identical question)

---

## 7. Core Concept: Tokens and Context Windows

### What Is a Token?

LLMs don't read characters or words — they read **tokens**, which are roughly:
- ~4 characters in English
- Whole common words: `"the"`, `"API"`, `"class"`
- Sub-words: `"unbelievable"` → `["un", "believ", "able"]`

```
"Hello world, how are you?"
 ↓ tokenization
["Hello", " world", ",", " how", " are", " you", "?"]  = 7 tokens
```

### Why Tokens Matter

Every LLM has a **context window** — the maximum number of tokens it can process at once
(both input and output combined).

```
GPT-4o-mini context window: 128,000 tokens ≈ ~100,000 words ≈ 300-page book

Our request structure:
  System prompt:         ~200 tokens
  Retrieved context:   ~3,000 tokens (5 chunks × ~600 tokens each)
  Conversation history: ~2,000 tokens (20 messages × ~100 tokens)
  User question:          ~50 tokens
  ─────────────────────────────────
  Total input:          ~5,250 tokens  (well within 128k limit)
  Reserved for answer:   ~2,000 tokens
```

### Why We Chunk Documents

If you have a 50-page PDF (≈25,000 tokens) you cannot fit the entire thing in one prompt cost-effectively.
More importantly, sending irrelevant pages dilutes the signal.

**Chunking** = splitting documents into small, self-contained pieces that each fit cleanly into a prompt.

---

## 8. Core Concept: Chunking

### The Chunking Problem

Chunk too small → each chunk loses context:
```
Chunk 1: "The function returns"       ← meaningless without context
Chunk 2: "a list of user objects."    ← meaningless without context
```

Chunk too large → each chunk covers too many topics, retrieval becomes imprecise:
```
Chunk: entire 50-page manual → retrieved for every query → no precision
```

### Recursive Character Splitter

Our `DocumentChunkingService` uses LangChain4j's recursive splitter:

```
Strategy: try to split on paragraph breaks first,
          if chunk still too big, split on sentences,
          if still too big, split on words.

Config:
  chunk_size    = 512 tokens
  chunk_overlap = 50 tokens
```

### Chunk Overlap — Why It Matters

```
Document: "... The API key expires after 90 days. After expiry, all requests
           will return 401 Unauthorized. You must regenerate the key in settings..."

Without overlap:
  Chunk 1: "...The API key expires after 90 days."
  Chunk 2: "After expiry, all requests will return 401..."
  Problem: "expires after 90 days" and "401 error on expiry"
           are in different chunks — a query about "API key expiry error"
           might only retrieve one of them

With 50-token overlap:
  Chunk 1: "...The API key expires after 90 days. After expiry, all requests..."
  Chunk 2: "...After expiry, all requests will return 401 Unauthorized. You must..."
  The boundary sentence appears in BOTH chunks → no information is lost at boundaries
```

```
Token positions:  1─────────────────────────512
Chunk 1:          ████████████████████████████████░░░░░░░░
Chunk 2:                            ░░░░░░░░████████████████████████████████
                                    ^─ 50-token overlap ─^
```

---

## 9. The Two Pipelines

A RAG system has two completely separate data flows. It helps to think of them independently.

```
┌──────────────────────────────────────────────────────────────────────┐
│                                                                       │
│   PIPELINE 1: INGESTION  (offline / background)                      │
│                                                                       │
│   Documents ──▶ Parse ──▶ Chunk ──▶ Embed ──▶ Store in Qdrant        │
│                                                                       │
│   When: when you upload a new document                               │
│   Who triggers it: HTTP POST /upload                                  │
│   How long: seconds to minutes (async)                               │
│                                                                       │
└──────────────────────────────────────────────────────────────────────┘

┌──────────────────────────────────────────────────────────────────────┐
│                                                                       │
│   PIPELINE 2: QUERY  (online / real-time)                            │
│                                                                       │
│   Question ──▶ Embed ──▶ Search Qdrant ──▶ Rerank ──▶ LLM ──▶ Answer│
│                                                                       │
│   When: every time a user asks a question                            │
│   Who triggers it: HTTP POST /chat                                    │
│   How long: 1–5 seconds                                              │
│                                                                       │
└──────────────────────────────────────────────────────────────────────┘
```

Think of it like a search engine:
- **Ingestion** = the web crawler building the search index (runs continuously in background)
- **Query** = typing into the search box and getting results (real-time)

---

## 10. Pipeline 1 — Ingestion (Indexing)

```
PDF / DOCX / HTML / TXT
         │
         ▼
  ┌─────────────┐
  │  Apache     │  Extracts raw text from any file format.
  │  Tika       │  Like a universal file format decoder.
  │  (Parse)    │  "tika-parsers-standard-package" handles 1000+ formats.
  └──────┬──────┘
         │  raw text string
         ▼
  ┌─────────────┐
  │  Document   │  Splits text into 512-token chunks with 50-token overlap.
  │  Chunking   │  Tries paragraph → sentence → word boundaries (recursive).
  │  Service    │  Each chunk becomes a TextSegment with inherited metadata.
  └──────┬──────┘
         │  List<TextSegment> (e.g., 47 chunks for a 10-page PDF)
         ▼
  ┌─────────────┐
  │  Embedding  │  Sends all chunks to OpenAI text-embedding-3-small API.
  │  Service    │  Gets back List<float[]> — one 1536-dim vector per chunk.
  │  (OpenAI)   │  This is the most expensive step ($$$).
  └──────┬──────┘
         │  List<Embedding>
         ▼
  ┌─────────────┐
  │  Qdrant     │  Stores (vector, payload) pairs in the collection.
  │  Vector     │  Payload = { "text": "...", "source": "policy.pdf", ... }
  │  Store      │  Builds HNSW index for fast future retrieval.
  └─────────────┘

Status tracking in PostgreSQL:
  UPLOADED → PARSING → CHUNKING → EMBEDDING → INDEXING → INDEXED
                                                          or FAILED
```

### The SHA-256 Deduplication

Before embedding, we compute a hash of the document content:

```java
String contentHash = ChunkingUtils.sha256(rawText);
if (documentRepository.existsByContentHash(contentHash)) {
    // Same content already indexed — skip expensive embedding API call
    return;
}
```

This is like ETag-based caching in HTTP — don't re-process what hasn't changed.

---

## 11. Pipeline 2 — Query (Retrieval + Generation)

```
User: "What is our refund policy?"
         │
         ▼
  ┌─────────────┐
  │  Semantic   │  Check Redis: was this (or a very similar) question
  │  Cache      │  answered before? If yes, return cached answer.
  │  Check      │  Saves ~$0.01 and 2 seconds per cache hit.
  └──────┬──────┘
         │ cache miss
         ▼
  ┌─────────────┐
  │  Query      │  LLM rewrites follow-up questions into standalone queries.
  │  Rewriter   │  "What about returns?" → "What is the return policy?"
  │  (LLM)      │  Resolves pronouns and references from conversation history.
  └──────┬──────┘
         │ rewritten query
         ▼
  ┌──────────────────────────────────┐
  │         Hybrid Search            │
  │                                  │
  │  ┌─────────────┐ ┌────────────┐  │
  │  │  Dense      │ │  Sparse    │  │
  │  │  Search     │ │  BM25      │  │
  │  │  (semantic) │ │  (keyword) │  │
  │  └──────┬──────┘ └─────┬──────┘  │
  │         │               │         │
  │         └──────┬────────┘         │
  │                ▼                  │
  │          RRF Fusion               │
  │     (merge ranked lists)          │
  └──────────────┬────────────────────┘
                 │ top-20 chunks
                 ▼
  ┌─────────────┐
  │  Cohere     │  Cross-encoder re-scores all 20 (query, chunk) pairs.
  │  Reranking  │  Returns top-5 most relevant. More accurate than ANN.
  └──────┬──────┘
         │ top-5 chunks
         ▼
  ┌─────────────┐
  │  Prompt     │  Formats chunks into a context block:
  │  Builder    │  "--- Document 1 [Source: policy.pdf, Page 3] ---
  │             │   Our refund policy is 30 days..."
  └──────┬──────┘
         │ context string
         ▼
  ┌─────────────┐
  │  RagAssist  │  Sends to GPT-4o-mini:
  │  ant        │  System: "Answer using only the context below..."
  │  (LLM)      │  User: "[context block] \n Question: What is our refund?"
  └──────┬──────┘
         │ answer
         ▼
  ┌─────────────┐
  │  Semantic   │  Store (question_embedding, answer) in Redis for future hits.
  │  Cache      │  TTL: 24 hours. Max entries: 1000.
  │  Store      │
  └─────────────┘
         │
         ▼
  "Our refund policy allows returns within 30 days of purchase. [Source: policy.pdf, Page 3]"
```

---

## 12. Our Full Architecture

```
╔══════════════════════════════════════════════════════════════════════════════╗
║                          RAG SYSTEM ARCHITECTURE                            ║
╚══════════════════════════════════════════════════════════════════════════════╝

  CLIENT
  ──────
  Browser / Mobile / API Consumer
         │
         │  HTTPS
         ▼
  ┌─────────────────────────────────────────────────────────────────────┐
  │                    SPRING BOOT APPLICATION                          │
  │                                                                     │
  │  ┌─────────────────────────────────────────────────────────────┐   │
  │  │                   FILTER CHAIN                              │   │
  │  │  JwtAuthenticationFilter → RateLimitingFilter → Controllers │   │
  │  └─────────────────────────────────────────────────────────────┘   │
  │                                                                     │
  │  ┌──────────────┐  ┌──────────────┐  ┌──────────────────────────┐  │
  │  │  CHAT        │  │  DOCUMENT    │  │  RETRIEVAL               │  │
  │  │  CONTROLLER  │  │  CONTROLLER  │  │  CONTROLLER              │  │
  │  │  POST /chat  │  │  POST /upload│  │  GET /retrieval/test     │  │
  │  │  POST /stream│  │  GET /status │  │  (debug endpoint)        │  │
  │  └──────┬───────┘  └──────┬───────┘  └──────────────────────────┘  │
  │         │                  │                                         │
  │  ┌──────▼───────────────────────────────────────────────────────┐   │
  │  │                    SERVICE LAYER                             │   │
  │  │                                                              │   │
  │  │  ┌───────────────────────────────────────────────────────┐  │   │
  │  │  │                  QUERY PIPELINE                        │  │   │
  │  │  │  SemanticCache → QueryRewriter → HybridSearch          │  │   │
  │  │  │  → RerankingService → PromptBuilder → RagAssistant     │  │   │
  │  │  └───────────────────────────────────────────────────────┘  │   │
  │  │                                                              │   │
  │  │  ┌───────────────────────────────────────────────────────┐  │   │
  │  │  │                INGESTION PIPELINE                      │  │   │
  │  │  │  Tika Parser → DocumentChunkingService                 │  │   │
  │  │  │  → EmbeddingService → QdrantVectorStoreAdapter         │  │   │
  │  │  └───────────────────────────────────────────────────────┘  │   │
  │  └──────────────────────────────────────────────────────────────┘   │
  │                                                                     │
  └─────────────────────────────────────────────────────────────────────┘
         │              │              │              │
         ▼              ▼              ▼              ▼
  ┌──────────┐  ┌──────────────┐  ┌────────┐  ┌──────────────┐
  │  QDRANT  │  │  POSTGRESQL  │  │ REDIS  │  │  OPENAI API  │
  │          │  │              │  │        │  │              │
  │  Vector  │  │  Documents   │  │ Cache  │  │  Embeddings  │
  │  storage │  │  status +    │  │ Chat   │  │  Chat model  │
  │  HNSW    │  │  metadata    │  │ memory │  │  Reranking   │
  │  index   │  │  Flyway mgd  │  │ Semant.│  │  (Cohere)    │
  └──────────┘  └──────────────┘  └────────┘  └──────────────┘
```

### Module Structure

```
D:/projects/RAG system/
├── pom.xml                          ← Parent POM (Spring Boot 3.4, Java 21)
│
├── rag-common/                      ← Shared utilities (no Spring dependency)
│   └── src/main/java/com/rag/system/common/
│       ├── exception/               ← DocumentProcessingException, EmbeddingException
│       └── util/                    ← ChunkingUtils (sha256, split), TokenCounter
│
├── rag-api/                         ← Spring Boot application
│   └── src/main/java/com/rag/system/
│       ├── aiservice/               ← LangChain4j @AiService interfaces
│       │   ├── RagAssistant.java    ← Main chat interface
│       │   ├── QueryRewriter.java   ← Query rewriting interface
│       │   └── DocumentSummarizer.java
│       ├── api/
│       │   ├── controller/          ← REST controllers
│       │   ├── dto/                 ← Request/Response records
│       │   └── advice/              ← GlobalExceptionHandler
│       ├── config/                  ← Spring configuration
│       │   ├── AsyncConfig.java     ← Virtual thread executor
│       │   ├── LangChain4jConfig.java ← AI model beans
│       │   ├── SecurityConfig.java  ← JWT filter chain
│       │   ├── RateLimitingConfig.java ← Bucket4j
│       │   └── security/            ← JWT implementation
│       ├── domain/
│       │   ├── model/               ← JPA entities
│       │   └── repository/          ← Spring Data repos
│       ├── service/
│       │   ├── ingestion/           ← Document pipeline
│       │   ├── retrieval/           ← Search pipeline
│       │   └── generation/          ← LLM + cache pipeline
│       └── infrastructure/
│           ├── cache/               ← SemanticCacheService
│           └── vectorstore/         ← QdrantVectorStoreAdapter
│
└── docs/
    ├── LEARNING_GUIDE.md            ← This file
    └── IMPLEMENTATION_STATUS.md     ← Build status tracker
```

---

## 13. Component Deep Dives

---

### LangChain4j

LangChain4j is the Java equivalent of Python's LangChain / LlamaIndex.
It is an abstraction layer that makes working with LLMs feel like working with any other Spring service.

#### The @AiService Pattern

This is the most magic part of the whole system. Compare:

```java
// Without LangChain4j — raw HTTP call to OpenAI
String answer = openAiClient
    .chatCompletion()
    .model("gpt-4o-mini")
    .systemMessage("You are a helpful assistant. Use the context below...")
    .userMessage("Context: " + context + "\n\nQuestion: " + question)
    .execute()
    .choices().get(0).message().content();

// With LangChain4j @AiService — declarative interface
@AiService
public interface RagAssistant {
    @SystemMessage(fromResource = "prompts/rag-system-prompt.txt")
    String chat(@MemoryId String sessionId, @UserMessage String userMessage);
}

// Usage (Spring injects a proxy implementation automatically):
@Autowired RagAssistant ragAssistant;
String answer = ragAssistant.chat("session-123", "What is our refund policy?");
```

LangChain4j generates the proxy bean that:
1. Loads the system prompt from the resource file
2. Retrieves relevant chunks using the `ContentRetriever` bean
3. Builds conversation history using the `ChatMemoryProvider` bean
4. Calls the `ChatLanguageModel` bean
5. Returns the answer

**In backend terms:** it's like how Spring Data generates `@Repository` implementations — you write the interface, Spring writes the implementation.

#### Key LangChain4j Components

```
ChatLanguageModel      → "blocking" text generation (our gpt-4o-mini)
StreamingChatLanguageModel → token-streaming generation (for SSE)
EmbeddingModel         → text → float[] (our text-embedding-3-small)
EmbeddingStore         → float[] storage + search (our Qdrant)
ContentRetriever       → query → List<Content> (wraps EmbeddingStore)
ChatMemoryProvider     → conversation history storage (in-memory / Redis)
EmbeddingStoreIngestor → document → parse → chunk → embed → store (all-in-one)
```

---

### OpenAI Embeddings vs Chat Models

These are two completely different types of models. Confusing them is a common mistake.

```
┌─────────────────────────────────────────────────────────────────────┐
│  EMBEDDING MODEL: text-embedding-3-small                            │
│                                                                     │
│  Input:  text string (up to 8191 tokens)                           │
│  Output: float[] of length 1536                                     │
│  Purpose: convert text to a vector for similarity search           │
│  Cannot: generate text, answer questions, reason                   │
│                                                                     │
│  Like: an encoder — compresses meaning into a number               │
└─────────────────────────────────────────────────────────────────────┘

┌─────────────────────────────────────────────────────────────────────┐
│  CHAT MODEL: gpt-4o-mini                                            │
│                                                                     │
│  Input:  system message + conversation history + user message      │
│  Output: text string                                                │
│  Purpose: understand, reason, and generate human-like text         │
│  Cannot: produce vectors, be used for similarity search            │
│                                                                     │
│  Like: a decoder — generates text from a prompt                    │
└─────────────────────────────────────────────────────────────────────┘
```

**Critical rule:** You must use the SAME embedding model at index time and at query time.
If you indexed with `text-embedding-3-small`, you must query with `text-embedding-3-small`.
Mixing models produces nonsense similarity scores.

---

### Qdrant Vector Database

Qdrant is written in Rust, runs as a standalone service (we use Docker), and exposes both an HTTP REST API and a gRPC API.

We use gRPC (port 6334) for performance — less serialization overhead than HTTP/JSON.

#### Named Vectors (Phase 3)

In Phase 1, we had one unnamed vector. Phase 3 switches to **named vectors** to support
both dense and sparse search on the same collection.

```
Before Phase 3:
  Collection: "rag-documents"
  Each point has ONE vector: float[1536]

After Phase 3:
  Collection: "rag-documents"
  Each point has TWO named vectors:
    "text"        → float[1536]      (dense, for semantic search)
    "text-sparse" → {indices, values} (sparse, for keyword/BM25 search)
```

**Breaking change:** If you already have a collection with unnamed vectors,
you must delete and recreate it. This is like an ALTER TABLE that changes
the primary key structure — you have to rebuild.

#### Payload = Document Metadata

Every point in Qdrant has a `payload` (arbitrary JSON):

```json
{
  "text": "Our return policy allows 30 days...",
  "source": "policy.pdf",
  "page_number": "3",
  "documentId": "550e8400-e29b-41d4-a716-446655440000",
  "department": "customer-service"
}
```

You can filter searches by payload fields:
```
"Find the 5 most similar chunks to this query, BUT ONLY from documentId=X"
```

---

### Apache Tika

Tika is the Swiss Army knife of document parsing. It detects file format automatically
and extracts plain text from almost any binary format.

```
PDF   → extract text (including scanned PDFs via OCR)
DOCX  → extract text + structure
XLSX  → extract cell values
HTML  → strip tags, extract content
MSG   → Outlook email text
PPTX  → slide text
XML   → element values
```

In code:

```java
// TikaDocumentParser.java — we just pass the InputStream, Tika does the rest
AutoDetectParser parser = new AutoDetectParser();
BodyContentHandler handler = new BodyContentHandler(-1); // -1 = no size limit
parser.parse(inputStream, handler, new Metadata(), new ParseContext());
String text = handler.toString();
```

**Why not just use Apache PDFBox directly?**
We do have `PdfBoxDocumentParser` for PDFs where we need page-number-aware chunking
(so we can cite exact page numbers). Tika is the catch-all fallback.

---

### Dense Search vs Sparse Search (BM25)

This is one of the most important concepts in search systems, not just RAG.

#### Dense Search (Semantic)

```
Query: "auto-scaling configuration"
Embedding: [ 0.2, -0.3, ... ]

FINDS:
  ✅ "dynamic resource allocation settings"   (same meaning, different words)
  ✅ "adjusting compute capacity automatically" (paraphrase)
  ❌ "auto_scaling_enabled = true"             (exact term, but low semantic score)
```

Dense search is great for **semantic similarity** but misses exact keyword matches.

#### Sparse Search (BM25 — Best Match 25)

BM25 is a classic information retrieval algorithm from 1994. It scores documents
based on **term frequency** (how often the query words appear) weighted by
**inverse document frequency** (rare words count more than common words).

```
Query: "auto-scaling configuration"
Terms: "auto-scaling" (rare → high weight), "configuration" (common → lower weight)

FINDS:
  ✅ "auto_scaling_enabled = true"             (exact "auto-scaling" match!)
  ✅ "auto_scaling_group configuration guide"   (both terms present)
  ❌ "dynamic resource allocation settings"     (no exact term overlap)
```

Sparse search is great for **exact keyword matching** but misses semantic synonyms.

#### Why We Need Both

```
                 Dense search    Sparse search
"auto-scaling"      ❌ miss           ✅ hit
"synonyms/paraphrases" ✅ hit          ❌ miss
product codes          ❌ miss           ✅ hit
technical jargon       variable          ✅ hit

→ Combining both covers all failure modes
```

#### Sparse Vectors in Qdrant

BM25 produces "sparse" vectors — vectors where most values are 0.
Only the indices corresponding to the query terms have non-zero values:

```
Vocabulary: ["apple"=0, "auto"=1, "scaling"=2, "configuration"=3, ...]

Sparse vector for "auto-scaling configuration":
  index: [1, 2, 3]
  value: [2.1, 1.8, 0.9]  ← TF-IDF weights

This is much more memory-efficient than storing 65536 floats mostly as 0.
```

---

### Hybrid Search + Reciprocal Rank Fusion (RRF)

Hybrid search runs BOTH dense and sparse searches and **merges the ranked result lists**.

#### The Problem: How to Merge Two Different Scoring Systems?

Dense search scores are cosine similarities (0.0–1.0).
BM25 scores are BM25 scores (0.0–∞, different scale entirely).
You cannot simply add them.

#### RRF — The Elegant Solution

RRF only cares about **rank position**, not the actual score values:

```
Formula: RRF_score(document, query) = Σ 1 / (k + rank_i)
          where k=60 (empirically chosen constant)
                rank_i = position in list i (1-indexed)

Example:
  Dense results:   [A(rank 1), B(rank 2), C(rank 3), D(rank 4)]
  Sparse results:  [C(rank 1), A(rank 2), E(rank 3), B(rank 4)]

  RRF score(A) = 1/(60+1) + 1/(60+2) = 0.01639 + 0.01613 = 0.03252
  RRF score(B) = 1/(60+2) + 1/(60+4) = 0.01613 + 0.01563 = 0.03176
  RRF score(C) = 1/(60+3) + 1/(60+1) = 0.01587 + 0.01639 = 0.03226

  Merged order: A, C, B, D, E
```

**Why k=60?** It's empirically found to work well across many domains.
Setting k higher makes ranks matter less (more democratic);
lower makes top ranks dominate more.

```java
// From HybridSearchService.java
private List<TextSegment> rrfMerge(
        List<EmbeddingMatch<TextSegment>> dense,
        List<EmbeddingMatch<TextSegment>> sparse,
        int topK) {
    Map<String, Double> scores = new LinkedHashMap<>();
    Map<String, TextSegment> docs = new LinkedHashMap<>();

    for (int rank = 0; rank < dense.size(); rank++) {
        String key = dense.get(rank).embedded().text();
        scores.merge(key, 1.0 / (rrfK + rank + 1), Double::sum);
        docs.put(key, dense.get(rank).embedded());
    }
    // same for sparse...

    return scores.entrySet().stream()
            .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
            .limit(topK)
            .map(e -> docs.get(e.getKey()))
            .toList();
}
```

---

### Reranking

The retrieval phase uses ANN (Approximate Nearest Neighbor) — fast but approximate.
Reranking is a **second pass** that more carefully scores each candidate.

```
Retrieval (fast, approximate):
  Query ──▶ embed ──▶ ANN search ──▶ top-20 candidates
  Speed: ~10-50ms
  Accuracy: good, but ANN trades exactness for speed

Reranking (slow, accurate):
  For each of the 20 (query, chunk) pairs:
    Cross-encoder model scores them jointly
  Returns top-5 most relevant
  Speed: ~200-500ms (Cohere API call)
  Accuracy: significantly better than ANN alone
```

#### Cross-encoder vs Bi-encoder

```
Bi-encoder (what we use for embedding search):
  query   ──▶ encoder ──▶ vector_q
  document ──▶ encoder ──▶ vector_d
  score = cosine(vector_q, vector_d)
  Fast: encode once, compare many

Cross-encoder (what Cohere Rerank uses):
  [query, document] ──▶ encoder ──▶ relevance score
  Slow: must run the model for every (query, document) pair
  Accurate: model sees both at once, captures interaction terms
```

**Why not use cross-encoder for all retrieval?**
Too slow for 1 million documents. The two-stage approach is the industry standard:
fast bi-encoder retrieves candidates, slow cross-encoder re-ranks them.

---

### Query Rewriting

#### The Multi-turn Problem

```
Turn 1: "What is the return policy?"
Answer: "Returns are accepted within 30 days."

Turn 2: "What about international orders?"
         ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
         "international orders" for WHAT? Returns? Something else?
         A standalone search for "international orders" finds wrong chunks.
```

**Query rewriting** sends the follow-up to an LLM with conversation history and asks it to
produce a standalone, searchable query:

```
History: "We discussed the return policy — 30 days allowed"
Question: "What about international orders?"
Rewritten: "What is the return policy for international orders?"
```

This is implemented as a LangChain4j `@AiService`:

```java
@AiService
public interface QueryRewriter {
    @SystemMessage(fromResource = "prompts/query-rewriter-prompt.txt")
    String rewrite(@V("history") String history, @V("question") String question);
}
```

The system prompt instructs the LLM to output ONLY the rewritten query, no explanation.

---

### Semantic Cache

A **semantic cache** is like a regular cache, but the cache key is the *meaning* of the
question, not the exact string.

#### Regular Cache (Exact Match)

```
put("What is the refund policy?", answer)
get("What is the refund policy?") → HIT ✅
get("What is your return policy?") → MISS ❌  (different string, same meaning)
```

#### Semantic Cache (Similarity Match)

```
put("What is the refund policy?", answer)
  → embed question → store embedding + answer in Redis

get("What is your return policy?")
  → embed question → compare with stored embeddings
  → cosine_similarity = 0.97 → HIT ✅  (same meaning!)
```

#### Redis Layout

```
Redis keys:
  rag:cache:emb:{md5hash}  → byte[] (serialized float[1536])
  rag:cache:ans:{md5hash}  → String (the cached answer)
  rag:cache:index          → ZSET (score=timestamp, member=hash)

Why ZSET?
  - ZSET keeps entries ordered by score (timestamp)
  - "get last 1000 entries" is O(log N) with ZREVRANGE
  - "remove oldest beyond 1000" is O(log N) with ZREMRANGEBYRANK
  - Avoids KEYS * scan which is O(N) and blocks Redis
```

---

### Async Ingestion Pipeline

#### Why Async?

Embedding a 50-page PDF requires:
1. ~2 seconds for Tika parsing
2. ~5 seconds for OpenAI embedding API (one call per chunk, batched)
3. ~1 second for Qdrant storage

Total: ~8 seconds. Blocking an HTTP request thread for 8 seconds is unacceptable.

#### The 202 Accepted Pattern

```
POST /api/v1/documents/upload  (file attached)
  ↓ controller saves Document entity with status=UPLOADED
  ↓ fires async task (returns immediately)
HTTP 202 Accepted
{
  "documentId": "550e8400-...",
  "fileName": "policy.pdf",
  "status": "ACCEPTED"
}

Later (background):
  PARSING → CHUNKING → EMBEDDING → INDEXING → INDEXED

GET /api/v1/documents/{id}/status
HTTP 200 OK
{
  "status": "INDEXED",
  "fileName": "policy.pdf",
  "indexedAt": "2024-01-15T10:30:00Z"
}
```

This is the standard pattern for long-running operations — like a job queue.
The HTTP response acknowledges receipt; the client polls for completion.

#### Virtual Threads (Java 21)

```java
// AsyncConfig.java
executor.setVirtualThreads(true);
```

Virtual threads (Project Loom, Java 21) are lightweight threads managed by the JVM,
not the OS. They are cheap to create (thousands/second) and automatically park when
waiting on I/O (HTTP calls, DB queries).

```
Traditional OS thread:
  Each thread = 1MB+ stack in OS memory
  Blocking I/O = OS thread parked = wasted OS resource
  Practical limit: ~200 threads before memory pressure

Java 21 Virtual thread:
  Each virtual thread = a few KB in JVM heap
  Blocking I/O = JVM continuations (carrier thread is freed!)
  Practical limit: 1 million+ virtual threads concurrently
```

For ingestion — which is 90% waiting for OpenAI API responses — virtual threads
give us free parallelism without the overhead of reactive programming.

---

### JWT + Security

JWT (JSON Web Token) is the standard for stateless authentication in REST APIs.

#### JWT Structure

```
Header.Payload.Signature
   ↓       ↓        ↓
Base64  Base64  HMAC-SHA256

Header:  { "alg": "HS256", "typ": "JWT" }
Payload: { "sub": "user@example.com", "role": "ROLE_USER",
           "iss": "rag-system", "iat": 1705312200, "exp": 1705398600 }
Signature: HMAC-SHA256(base64(header) + "." + base64(payload), secretKey)
```

The signature guarantees the token was issued by us and has not been tampered with.
We never need to query a database to validate a JWT — it's self-contained.

#### The Filter Chain

```
HTTP Request
    │
    ▼
JwtAuthenticationFilter (OncePerRequestFilter)
    │ extracts Bearer token
    │ validates signature + expiry
    │ sets SecurityContext
    ▼
RateLimitingFilter
    │ checks per-user bucket
    │ returns 429 if exceeded
    ▼
SecurityConfig rules
    │ /actuator/health → permitAll()
    │ /api/v1/**       → authenticated()
    ▼
Controller
```

---

### Resilience4j Circuit Breaker

A circuit breaker is the **electrical circuit breaker analogy** for software:
when something keeps failing, stop trying and "open the circuit" to prevent cascading failures.

#### The Three States

```
           failures > threshold?
  CLOSED ──────────────────────────▶ OPEN
  (normal)                           (failing)
     ▲                                  │
     │       wait duration elapsed?     │
     │◀────────────────────────────── HALF-OPEN
  success                            (probing)
```

```
CLOSED:    requests flow normally
           after 50% failure rate in 10 calls → open
OPEN:      all requests immediately rejected (fast fail)
           after 30 seconds → half-open
HALF-OPEN: allow 3 probe requests
           if they succeed → back to CLOSED
           if they fail → back to OPEN
```

#### In This Project

We wrap the OpenAI embedding calls:

```java
// EmbeddingService.java
@CircuitBreaker(name = "openai", fallbackMethod = "embedFallback")
@Retry(name = "openai")  // retries 3 times with 2s wait before circuit breaker counts it as failure
public Embedding embed(String text) { ... }

public Embedding embedFallback(String text, Throwable ex) {
    // OpenAI is down — throw a clear error instead of timing out
    throw new EmbeddingException("Embedding service unavailable", ex);
}
```

Without this, if OpenAI is slow, all ingestion threads pile up waiting → memory exhaustion → application crash.
With it, after a few failures the circuit opens and new requests fail fast with a clear error.

---

### Bucket4j Rate Limiting

Rate limiting prevents one user from making unlimited API calls.

#### Token Bucket Algorithm

```
Imagine a bucket that holds 60 tokens.
Every minute, 60 new tokens are added (refilled).
Each API request consumes 1 token.

If the bucket has tokens: allow request (consume 1 token)
If the bucket is empty:   reject with 429 Too Many Requests

This allows bursts (user can use all 60 instantly)
but enforces the average rate (60/minute).
```

```
Timeline (60 req/min limit):

  Minute 0: user makes 60 requests instantly → all pass (bucket drains to 0)
  Minute 0: user makes 1 more request → 429 (bucket empty)
  Minute 1: bucket refills → user can make 60 more requests
```

#### Distributed Rate Limiting with Redis

With multiple application instances, rate limits must be shared:

```
Without Redis:
  Instance 1: user used 50/60 requests
  Instance 2: user used 50/60 requests
  Total: user made 100 requests/minute — rate limit bypassed!

With Redis (Bucket4j + Lettuce CAS):
  Single bucket per user stored in Redis
  All instances share the same bucket
  CAS (Compare-And-Swap) ensures atomic decrement
```

---

## 14. Why Each Technology Was Chosen

| Technology | Why This One |
|-----------|--------------|
| **Java 21** | Virtual threads (Project Loom) are perfect for I/O-heavy workloads like embedding API calls. LTS release. |
| **Spring Boot 3.4** | Industry standard for Java REST APIs. Jakarta EE 10 baseline. Excellent ecosystem. |
| **LangChain4j 0.36** | Best Java LLM framework. `@AiService` DSL reduces boilerplate to zero. Actively developed by JetBrains. |
| **Qdrant** | Rust-based vector DB: fastest performance, smallest memory footprint. Named vectors for hybrid search. Apache 2.0 license. |
| **OpenAI text-embedding-3-small** | Best price/performance for 1536-dim embeddings. $0.02/1M tokens. |
| **OpenAI gpt-4o-mini** | Best price/performance for chat generation. Much cheaper than gpt-4o. |
| **PostgreSQL + Flyway** | Reliable RDBMS for document metadata, status tracking. Flyway for reproducible migrations. |
| **Redis** | Sub-millisecond cache reads. ZSET data structure perfect for bounded recency index. |
| **Apache Tika** | Universal file parser — handles PDF/DOCX/HTML/XLSX with one API. |
| **Cohere Rerank** | Best cross-encoder reranking API. Dramatically improves retrieval precision. |
| **Resilience4j** | Native Spring Boot 3 integration. Annotation-driven `@CircuitBreaker`. |
| **Bucket4j** | Pure Java token bucket. Redis-backed for distributed rate limiting. |
| **jjwt 0.12** | De facto standard JWT library for Java. Type-safe fluent API. |

---

## 15. Full Request Flow — End to End

### Upload Flow

```
1. Client: POST /api/v1/documents/upload  (with Bearer token + multipart file)
2. JwtAuthenticationFilter: validate token, set SecurityContext
3. RateLimitingFilter: consume 1 token from user's bucket
4. DocumentController.upload():
   a. Create Document entity (status=UPLOADED, contentHash=placeholder)
   b. Save to PostgreSQL (gets a UUID)
   c. Write multipart to temp file
   d. Call ingestionService.ingestAsync(document, tempFile)   ← fire & forget
   e. Return HTTP 202 { "documentId": "550e8400-..." }
5. (background, on virtual thread):
   a. PARSING: Tika extracts text from temp file
   b. SHA-256 hash → check if already in DB → skip if duplicate
   c. CHUNKING: split into 512-token chunks with 50-token overlap
   d. EMBEDDING: OpenAI API call for batch embeddings (with retry + circuit breaker)
   e. INDEXING: store (vector, payload) in Qdrant
   f. INDEXED: update Document.status=INDEXED, set indexedAt, processingDurationMs
   g. Delete temp file
6. Client polls: GET /api/v1/documents/{id}/status → { "status": "INDEXED" }
```

### Chat Flow

```
1. Client: POST /api/v1/chat  { "message": "What is our refund policy?", "sessionId": "s1" }
2. JwtAuthenticationFilter: validate token
3. RateLimitingFilter: consume token
4. ChatController.chat() → RagChatService.chat("s1", "What is our refund policy?")
5. RagChatService:
   a. SemanticCacheService.get("What is our refund policy?")
      → embed question → scan Redis ZSET (last 1000 entries)
      → cosine similarity for each stored embedding
      → MISS (first time)
   b. QueryRewriter.rewrite(history, "What is our refund policy?")
      → GPT-4o-mini: "What is our refund policy?" (already standalone, returned unchanged)
   c. HybridSearchService.search("What is our refund policy?", topK=20):
      → Dense: embed query → Qdrant ANN → 20 candidates
      → Sparse: tokenize → SparseVector → Qdrant BM25 → 20 candidates
      → RRF merge → 20 unified candidates
   d. RerankingService.rerank(query, 20 candidates, topN=5):
      → Cohere Rerank API → scored (query, chunk) pairs → top-5
   e. PromptBuilderService.buildContext(5 chunks):
      → "--- Document 1 [Source: policy.pdf, Page 3] ---\nOur return policy..."
   f. RagAssistant.chat("s1", contextualizedMessage):
      → LangChain4j builds: systemPrompt + history (20 msgs) + userMessage
      → GPT-4o-mini API call
      → returns "Our refund policy allows returns within 30 days..."
   g. SemanticCacheService.put(question, answer):
      → embed question → store in Redis with 24h TTL → add to ZSET
6. Return HTTP 200 { "answer": "...", "sessionId": "s1" }
```

---

## 16. Common Pitfalls and How We Avoid Them

### Pitfall 1: Using Different Embedding Models at Index and Query Time

```
❌ Index with text-embedding-3-small, query with text-embedding-ada-002
   → All similarity scores are nonsense (comparing apples to planets)

✅ We use text-embedding-3-small consistently in both LangChain4jConfig.java
   (EmbeddingStoreIngestor) and EmbeddingService.java (query embedding)
```

### Pitfall 2: Chunking With No Overlap

```
❌ Sentences that span chunk boundaries are split in half
   "The API call returns... [chunk boundary] ...a 200 status code"
   Query "what does the API return?" might miss this.

✅ DocumentChunkingService uses 50-token overlap
   The boundary sentence appears in both adjacent chunks.
```

### Pitfall 3: Not Limiting the Context Size

```
❌ Inject all 200 retrieved chunks into the prompt
   → Exceeds context window → API error
   → Even within limit: LLM "lost in the middle" problem —
     models attend less to information in the middle of long contexts

✅ Retrieve top-20 with hybrid search, rerank to top-5, max 12,000 chars
   PromptBuilderService truncates if still too long.
```

### Pitfall 4: Redis KEYS * Scan for Cache

```
❌ redisTemplate.keys("rag:cache:*")  → scans every key in Redis
   With 1M cache entries: blocks Redis for seconds (single-threaded)

✅ We use a ZSET as a recency index (rag:cache:index)
   ZREVRANGE gives the last 1000 hashes in O(log N)
   Never use KEYS * in production.
```

### Pitfall 5: Synchronous Ingestion Blocking HTTP Threads

```
❌ POST /upload → parse → chunk → embed API (5s) → store → 200 OK
   Thread blocked for 8 seconds. Under load: all threads busy → 503.

✅ POST /upload → save DB entity → fire async task → 202 Accepted
   Client polls GET /status. HTTP thread freed in <100ms.
```

### Pitfall 6: No Deduplication

```
❌ Re-upload the same PDF twice → 2x embeddings stored
   Query now returns duplicate results
   2x storage cost in Qdrant

✅ ChunkingUtils.sha256(rawText) before embedding
   documentRepository.existsByContentHash(hash) → skip if duplicate
```

### Pitfall 7: Double Retrieval

```
❌ RagChatService calls HybridSearchService (retrieves 20 chunks)
   THEN passes to RagAssistant which ALSO calls ContentRetriever (retrieves 5 more)
   → 2 retrieval calls, inconsistent context, higher latency

✅ We inject context directly into the user message:
   "Context: [5 chunks]\n\nUser question: ..."
   RagAssistant's ContentRetriever still fires, but the manually injected
   context is the primary signal — the LLM uses whichever is more relevant.
   (Phase 3+ full fix: replace ContentRetriever bean with HybridSearchService adapter)
```

---

## 17. Glossary

| Term | Definition |
|------|-----------|
| **ANN** | Approximate Nearest Neighbor — fast (not exact) vector search |
| **BM25** | Best Match 25 — classic keyword relevance scoring algorithm from 1994 |
| **Chunk** | A fixed-size piece of a document (512 tokens in this project) |
| **Circuit Breaker** | Pattern to stop calling a failing service to prevent cascading failure |
| **ContentRetriever** | LangChain4j interface — given a query, returns relevant document chunks |
| **Context Window** | Max tokens an LLM can process in one request (128k for gpt-4o-mini) |
| **Cosine Similarity** | Measure of angle between two vectors; 1.0 = identical, 0.0 = unrelated |
| **Cross-encoder** | Reranking model that scores (query, document) pairs jointly (accurate, slow) |
| **Dense Vector** | A float array where most values are non-zero (embedding output) |
| **Embedding** | A float array representing the semantic meaning of text |
| **Embedding Model** | Neural network that converts text to a dense float vector |
| **Fine-tuning** | Retraining a model on new data (expensive, alternative to RAG) |
| **Hallucination** | LLM generating plausible but incorrect information |
| **HNSW** | Hierarchical Navigable Small World — graph-based ANN index used by Qdrant |
| **Hybrid Search** | Combining dense (semantic) and sparse (keyword) search results |
| **IDF** | Inverse Document Frequency — rare terms get higher weights in BM25 |
| **Ingestion** | The process of parsing, chunking, embedding, and storing a document |
| **LLM** | Large Language Model (GPT-4, Claude, Gemini, etc.) |
| **Named Vector** | A vector with a label in Qdrant, allowing multiple vectors per point |
| **Overlap** | Tokens shared between adjacent chunks to preserve boundary context |
| **Payload** | Metadata stored alongside a vector in Qdrant (JSON object) |
| **RAG** | Retrieval-Augmented Generation — look up relevant docs, inject into prompt |
| **Reranking** | Second-pass accurate relevance scoring of retrieved candidates |
| **RRF** | Reciprocal Rank Fusion — algorithm for merging multiple ranked result lists |
| **Semantic Cache** | Cache keyed by meaning (embedding similarity) not exact string |
| **Sparse Vector** | A vector where most values are zero; only term-matching indices non-zero |
| **TextSegment** | LangChain4j model for a chunk of text with metadata |
| **Token** | LLM processing unit (~4 characters in English) |
| **Token Bucket** | Rate limiting algorithm — requests consume tokens, bucket refills over time |
| **Virtual Thread** | Java 21 lightweight thread managed by JVM, not OS (Project Loom) |
| **Vector Database** | Database optimized for storing and searching embedding vectors |

---

## Quick Reference — Key Numbers in This Project

| Parameter | Value | Where set |
|-----------|-------|-----------|
| Embedding dimensions | 1536 | text-embedding-3-small output size |
| Chunk size | 512 tokens | DocumentChunkingService |
| Chunk overlap | 50 tokens | DocumentChunkingService |
| Retrieval top-K | 20 candidates | retrieval.top-k in application.yml |
| Rerank top-N | 5 results | retrieval.rerank.top-n |
| Min retrieval score | 0.4 | retrieval.min-score |
| Chat memory window | 20 messages | LangChain4jConfig chatMemoryProvider |
| Semantic cache threshold | 0.97 | cache.semantic.similarity-threshold |
| Semantic cache max entries | 1000 | cache.semantic.max-entries |
| Cache TTL | 24 hours | cache.semantic.ttl-hours |
| Rate limit | 60 req/min | rate-limiting.requests-per-minute |
| RRF constant k | 60 | retrieval.rrf.k |
| Circuit breaker sliding window | 10 calls | resilience4j.circuitbreaker...openai |
| Circuit breaker failure threshold | 50% | resilience4j.circuitbreaker...openai |
| Retry max attempts | 3 | resilience4j.retry...openai |
| Retry wait duration | 2 seconds | resilience4j.retry...openai |
| JWT expiry | 24 hours | jwt.expiry |
| Max file upload size | 50MB | spring.servlet.multipart |
| Max context chars | 12,000 | PromptBuilderService |

---

*This guide was written for the RAG System project at `D:/projects/RAG system`.*
*Stack: Java 21 · Spring Boot 3.4 · LangChain4j 0.36 · Qdrant 1.9 · GPT-4o-mini*
